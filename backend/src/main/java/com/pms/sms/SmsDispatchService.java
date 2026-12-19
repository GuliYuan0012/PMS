package com.pms.sms;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * 外部通道发送：通知写入后立即尝试发送（失败不阻断业务），失败记录由定时任务重试。
 *
 * <p>默认 app.sms.enabled=false → NoopSmsSender，只记录 SKIPPED，不真正发送。
 */
@Service
public class SmsDispatchService {

    private static final Logger log = LoggerFactory.getLogger(SmsDispatchService.class);
    private static final int MAX_CONTENT = 500;

    private final JdbcTemplate jdbc;
    private final SmsSender smsSender;
    private final int maxAttempts;
    private final int intervalMinutes;

    public SmsDispatchService(JdbcTemplate jdbc, SmsSender smsSender,
                              @Value("${app.sms.retry.max-attempts:3}") int maxAttempts,
                              @Value("${app.sms.retry.interval-minutes:5}") int intervalMinutes) {
        this.jdbc = jdbc;
        this.smsSender = smsSender;
        this.maxAttempts = maxAttempts;
        this.intervalMinutes = intervalMinutes;
    }

    /** 通知落库后调用：渲染模板 → 写发送记录 → 尝试发送。任何异常都不外抛。 */
    public void dispatch(Long notificationId, Long userId, String type, String title, String content) {
        if (userId == null) {
            return;
        }
        try {
            String phone = null;
            List<String> phones = jdbc.query("select phone from sys_user where id = ?",
                    (rs, i) -> rs.getString(1), userId);
            if (!phones.isEmpty()) {
                phone = phones.get(0);
            }
            Map<String, String> tpl = render(type, title, content);
            jdbc.update("insert into notification_send_record (notification_id, user_id, channel, phone, template_code, content, status) "
                            + "values (?, ?, 'SMS', ?, ?, ?, 'PENDING')",
                    notificationId, userId, phone, tpl.get("code"), tpl.get("content"));
            Long recordId = jdbc.queryForObject("select last_insert_id()", Long.class);
            if (phone == null || phone.isBlank()) {
                jdbc.update("update notification_send_record set status = 'SKIPPED', last_error = ?, attempts = 0 where id = ?",
                        "接收人未登记手机号", recordId);
                return;
            }
            attemptSend(recordId, phone, tpl.get("content"));
        } catch (Exception ex) {
            log.warn("外部通道发送流程失败（已忽略，不影响业务）: userId={}, type={}, err={}",
                    userId, type, ex.getMessage());
        }
    }

    private void attemptSend(Long recordId, String phone, String content) {
        Integer current = jdbc.queryForObject(
                "select attempts from notification_send_record where id = ?", Integer.class, recordId);
        int attempts = (current == null ? 0 : current) + 1;
        SmsSendResult result;
        try {
            result = smsSender.send(phone, content);
        } catch (Exception ex) {
            result = SmsSendResult.fail("发送异常：" + ex.getMessage());
        }
        if (result == null) {
            result = SmsSendResult.fail("发送方无返回");
        }
        if (result.skipped()) {
            jdbc.update("update notification_send_record set status = 'SKIPPED', attempts = ?, last_error = ?, "
                    + "next_retry_at = null where id = ?", attempts, trim(result.message()), recordId);
        } else if (result.success()) {
            jdbc.update("update notification_send_record set status = 'SUCCESS', attempts = ?, last_error = null, "
                    + "sent_at = now(), next_retry_at = null where id = ?", attempts, recordId);
        } else {
            LocalDateTime next = attempts < maxAttempts ? LocalDateTime.now().plusMinutes(intervalMinutes) : null;
            jdbc.update("update notification_send_record set status = 'FAILED', attempts = ?, last_error = ?, "
                    + "next_retry_at = ? where id = ?", attempts, trim(result.message()), next, recordId);
        }
    }

    /** 定时重试：每 5 分钟扫描失败记录，未超过最大次数则重发。 */
    @Scheduled(cron = "${app.sms.retry.cron:0 */5 * * * *}")
    public void retryScheduled() {
        try {
            retryFailed();
        } catch (Exception ex) {
            log.warn("短信重试任务异常（已忽略）: {}", ex.getMessage());
        }
    }

    /** 手动/定时共用：重试失败记录，返回扫描数与成功数。 */
    public Map<String, Object> retryFailed() {
        int max = Math.max(1, maxAttempts);
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select id, phone, content from notification_send_record "
                        + "where status = 'FAILED' and attempts < ? and (next_retry_at is null or next_retry_at <= now()) "
                        + "order by id limit 100", max);
        int success = 0;
        int stillFailed = 0;
        for (Map<String, Object> row : rows) {
            Long id = ((Number) row.get("id")).longValue();
            String phone = row.get("phone") == null ? null : String.valueOf(row.get("phone"));
            String content = String.valueOf(row.get("content"));
            try {
                if (phone == null || phone.isBlank()) {
                    jdbc.update("update notification_send_record set status = 'SKIPPED', last_error = ? where id = ?",
                            "接收人未登记手机号", id);
                    continue;
                }
                attemptSend(id, phone, content);
            } catch (Exception ex) {
                log.warn("重试短信失败（继续处理下一条）: recordId={}, err={}", id, ex.getMessage());
            }
            String status = jdbc.queryForObject(
                    "select status from notification_send_record where id = ?", String.class, id);
            if ("SUCCESS".equals(status)) {
                success++;
            } else if ("FAILED".equals(status)) {
                stillFailed++;
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("scanned", rows.size());
        out.put("success", success);
        out.put("stillFailed", stillFailed);
        return out;
    }

    /** 渲染模板：按通知类型命中模板，否则 DEFAULT，再否则内置默认；支持 {title}/{content}/{type}。 */
    private Map<String, String> render(String type, String title, String content) {
        String code = type == null ? "SYSTEM" : type;
        String template = null;
        String templateCode = null;
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select code, content_template from notification_template where channel = 'SMS' and enabled = 1 "
                        + "and code in (?, 'DEFAULT') order by case when code = ? then 0 else 1 end", code, code);
        if (!rows.isEmpty()) {
            template = String.valueOf(rows.get(0).get("content_template"));
            templateCode = String.valueOf(rows.get(0).get("code"));
        }
        if (template == null) {
            template = "【物业】{title}。{content}";
            templateCode = "BUILTIN";
        }
        String rendered = template
                .replace("{title}", title == null ? "" : title)
                .replace("{content}", content == null ? "" : content)
                .replace("{type}", code);
        if (rendered.length() > MAX_CONTENT) {
            rendered = rendered.substring(0, MAX_CONTENT);
        }
        Map<String, String> out = new LinkedHashMap<>();
        out.put("code", templateCode);
        out.put("content", rendered);
        return out;
    }

    private String trim(String s) {
        if (s == null) {
            return null;
        }
        return s.length() > 500 ? s.substring(0, 500) : s;
    }
}

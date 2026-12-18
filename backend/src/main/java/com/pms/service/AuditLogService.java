package com.pms.service;

import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * 管理操作审计：写入 audit_logs。
 *
 * <p>约定：
 * <ul>
 *   <li><b>脱敏</b>：detail 中的 11 位手机号中间 4 位打码，18 位身份证号保留前 4 后 4；</li>
 *   <li><b>不阻断主流程</b>：写入失败只记一条 warn 日志，不向外抛异常；</li>
 *   <li>detail 以 JSON 对象保存：{"note":"..."}，双引号会被转义。</li>
 * </ul>
 */
@Service
public class AuditLogService {

    private static final Logger log = LoggerFactory.getLogger(AuditLogService.class);

    /** 11 位手机号（第二位为 3~9） */
    private static final Pattern PHONE = Pattern.compile("(?<!\\d)(1[3-9]\\d)\\d{4}(\\d{4})(?!\\d)");
    /** 18 位身份证号（17 位数字 + 校验位 X/x 或数字） */
    private static final Pattern ID_CARD = Pattern.compile("(?<![0-9A-Za-z])\\d{14}\\d{3}[0-9Xx](?![0-9A-Za-z])");

    private final JdbcTemplate jdbc;

    public AuditLogService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void record(Long actorId, String action, String target, String detail) {
        try {
            String safe = detail == null ? null : mask(detail);
            String json = safe == null ? null : "{\"note\":\"" + safe.replace("\\", "\\\\").replace("\"", "'") + "\"}";
            jdbc.update("INSERT INTO audit_logs (actor_id, action, target, detail_json) VALUES (?, ?, ?, ?)",
                    actorId == null ? 0L : actorId, action, target, json);
        } catch (Exception ex) {
            // 审计失败不影响主流程
            log.warn("写审计日志失败（已忽略）: action={}, target={}, err={}", action, target, ex.getMessage());
        }
    }

    /** 脱敏：身份证优先于手机号（身份证里也含数字串）。 */
    public static String mask(String text) {
        if (text == null || text.isEmpty()) {
            return text;
        }
        String out = ID_CARD.matcher(text).replaceAll(m -> m.group().substring(0, 4) + "**********" + m.group().substring(14));
        out = PHONE.matcher(out).replaceAll("$1****$2");
        return out;
    }
}

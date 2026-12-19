package com.pms.service;

import com.pms.common.BizException;
import com.pms.common.ErrorCode;
import com.pms.sms.SmsDispatchService;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 站内通知：业务事件写通知（失败不阻断主流程）、消息列表、标记已读、未读数、按类型筛选。 */
@Service
public class NotificationService {

    private static final Logger log = LoggerFactory.getLogger(NotificationService.class);
    private static final Set<String> TYPES = Set.of("BILL", "ORDER", "NOTICE", "SYSTEM");

    private final JdbcTemplate jdbc;
    private final SmsDispatchService smsDispatchService;

    public NotificationService(JdbcTemplate jdbc, SmsDispatchService smsDispatchService) {
        this.jdbc = jdbc;
        this.smsDispatchService = smsDispatchService;
    }

    /**
     * 写入一条站内通知。
     *
     * <p>使用 try-catch 保证「通知失败不阻断主流程」：任何异常只记 warn 日志，不向外抛。
     * 与业务处于同一事务（业务回滚则通知一起回滚），但通知语句失败时异常被吞掉，
     * 不会导致调用方事务中断。
     */
    public void notify(Long userId, String type, String title, String content, Long bizId) {
        if (userId == null) {
            return;
        }
        try {
            String t = type == null ? "SYSTEM" : type.trim().toUpperCase();
            if (!TYPES.contains(t)) {
                t = "SYSTEM";
            }
            String ti = title == null ? "通知" : title.trim();
            if (ti.length() > 100) {
                ti = ti.substring(0, 100);
            }
            String ct = content == null ? "" : content.trim();
            if (ct.length() > 500) {
                ct = ct.substring(0, 500);
            }
            jdbc.update("insert into notification (user_id, type, title, content, biz_id, is_read) "
                    + "values (?, ?, ?, ?, ?, 0)", userId, t, ti, ct, bizId);
            // 外部通道（短信）由 SmsDispatchService 决定是否真发；任何失败都不影响通知与业务
            try {
                Long notificationId = jdbc.queryForObject("select last_insert_id()", Long.class);
                if (notificationId != null) {
                    smsDispatchService.dispatch(notificationId, userId, t, ti, ct);
                }
            } catch (Exception ignore) {
                log.warn("外部通道派发失败（已忽略）: userId={}, err={}", userId, ignore.getMessage());
            }
        } catch (Exception ex) {
            log.warn("写入站内通知失败（已忽略，不阻断主流程）: userId={}, type={}, title={}, err={}",
                    userId, type, title, ex.getMessage());
        }
    }

    /** 给一组用户各写一条通知（同样失败不阻断）。 */
    public void notifyAll(List<Long> userIds, String type, String title, String content, Long bizId) {
        if (userIds == null) {
            return;
        }
        for (Long uid : userIds) {
            notify(uid, type, title, content, bizId);
        }
    }

    // ---------------- 查询 ----------------

    @Transactional(readOnly = true)
    public Map<String, Object> page(Long userId, String type, Boolean unreadOnly, int page, int pageSize) {
        int p = page < 1 ? 1 : page;
        int size = pageSize < 1 ? 10 : Math.min(pageSize, 50);
        StringBuilder sql = new StringBuilder(
                "select id, user_id, type, title, content, biz_id, is_read, created_at "
                        + "from notification where user_id = ?");
        List<Object> args = new ArrayList<>();
        args.add(userId);
        if (type != null && !type.isBlank()) {
            String t = type.trim().toUpperCase();
            if (!TYPES.contains(t)) {
                throw new BizException(ErrorCode.PARAM_INVALID, "通知类型不合法：" + type);
            }
            sql.append(" and type = ?");
            args.add(t);
        }
        if (Boolean.TRUE.equals(unreadOnly)) {
            sql.append(" and is_read = 0");
        }
        sql.append(" order by id desc");
        List<Map<String, Object>> all = jdbc.queryForList(sql.toString(), args.toArray());
        int from = Math.min((p - 1) * size, all.size());
        int to = Math.min(from + size, all.size());
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("list", all.subList(from, to));
        result.put("total", all.size());
        result.put("unreadCount", unreadCount(userId));
        return result;
    }

    @Transactional(readOnly = true)
    public long unreadCount(Long userId) {
        Long n = jdbc.queryForObject(
                "select count(*) from notification where user_id = ? and is_read = 0", Long.class, userId);
        return n == null ? 0L : n;
    }

    // ---------------- 标记已读 ----------------

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> markRead(Long userId, Long id) {
        int n = jdbc.update("update notification set is_read = 1 where id = ? and user_id = ?", id, userId);
        if (n == 0) {
            throw new BizException(ErrorCode.NOT_FOUND, "通知不存在");
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", id);
        out.put("read", true);
        out.put("unreadCount", unreadCount(userId));
        return out;
    }

    /** 批量已读：该用户全部未读。 */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> readAll(Long userId) {
        int n = jdbc.update("update notification set is_read = 1 where user_id = ? and is_read = 0", userId);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("updated", n);
        out.put("unreadCount", 0);
        return out;
    }

    /** 批量已读：按 id 集合（仅本人的）。 */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> readBatch(Long userId, List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_REQUIRED, "请选择要标记已读的通知");
        }
        if (ids.size() > 100) {
            throw new BizException(ErrorCode.PARAM_INVALID, "单次最多标记 100 条");
        }
        StringBuilder in = new StringBuilder();
        for (int i = 0; i < ids.size(); i++) {
            if (i > 0) {
                in.append(',');
            }
            in.append('?');
        }
        List<Object> args = new ArrayList<>();
        args.add(userId);
        args.addAll(ids);
        int n = jdbc.update("update notification set is_read = 1 where user_id = ? and is_read = 0 and id in (" + in + ")",
                args.toArray());
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("updated", n);
        out.put("unreadCount", unreadCount(userId));
        return out;
    }
}

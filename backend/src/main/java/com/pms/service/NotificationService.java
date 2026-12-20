package com.pms.service;

import com.pms.common.BizException;
import com.pms.common.ErrorCode;
import com.pms.sms.SmsDispatchService;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 站内通知：业务事件写通知（失败不阻断主流程）、消息列表、标记已读、未读数、按类型筛选。 */
@Service
public class NotificationService {

    private static final Logger log = LoggerFactory.getLogger(NotificationService.class);
    private final JdbcTemplate jdbc;
    private final SmsDispatchService smsDispatchService;
    private final ConfigService configService;

    @Autowired
    public NotificationService(JdbcTemplate jdbc, SmsDispatchService smsDispatchService, ConfigService configService) {
        this.jdbc = jdbc;
        this.smsDispatchService = smsDispatchService;
        this.configService = configService;
    }

    /** 兼容旧构造（单元测试/无配置兜底）：截断长度使用默认 100/500。 */
    public NotificationService(JdbcTemplate jdbc, SmsDispatchService smsDispatchService) {
        this(jdbc, smsDispatchService, null);
    }

    private int limit(String key, int defaultValue) {
        return configService == null ? defaultValue : Math.max(1, configService.getInt(key, defaultValue));
    }

    /**
     * 统一发送入口：写站内通知 + 可选外部通道（短信由 SmsDispatchService 负责，自带重试任务）。
     * 任何失败只 warn，不阻断主流程。
     */
    public void send(Long userId, NotificationType type, String title, String content, Long bizId) {
        sendQuietly(userId, type, title, content, bizId);
    }

    /**
     * 批量发送：每个用户独立写入，单个失败不影响其他用户；返回成功写入人数。
     * userIds 为空返回 0；重复用户自动去重。
     */
    public int sendBatch(Collection<Long> userIds, NotificationType type, String title, String content, Long bizId) {
        if (userIds == null || userIds.isEmpty()) {
            return 0;
        }
        Set<Long> distinct = new LinkedHashSet<>();
        for (Long uid : userIds) {
            if (uid != null) {
                distinct.add(uid);
            }
        }
        int ok = 0;
        for (Long uid : distinct) {
            if (sendQuietly(uid, type, title, content, bizId)) {
                ok++;
            }
        }
        return ok;
    }

    /** 写入一条通知并派发外部通道；返回是否写入成功。所有异常都被吞掉。 */
    private boolean sendQuietly(Long userId, NotificationType type, String title, String content, Long bizId) {
        if (userId == null) {
            return false;
        }
        try {
            NotificationType t = type == null ? NotificationType.SYSTEM : type;
            int maxTitle = limit("notification.title-max-length", 100);
            int maxContent = limit("notification.content-max-length", 500);
            String ti = title == null ? "通知" : title.trim();
            if (ti.length() > maxTitle) {
                ti = ti.substring(0, maxTitle);
            }
            String ct = content == null ? "" : content.trim();
            if (ct.length() > maxContent) {
                ct = ct.substring(0, maxContent);
            }
            jdbc.update("insert into notification (user_id, type, title, content, biz_id, is_read) "
                    + "values (?, ?, ?, ?, ?, 0)", userId, t.code(), ti, ct, bizId);
            // 可选外部通道：失败/异常都不影响已写入的站内通知
            try {
                Long notificationId = jdbc.queryForObject("select last_insert_id()", Long.class);
                if (notificationId != null) {
                    smsDispatchService.dispatch(notificationId, userId, t.code(), ti, ct);
                }
            } catch (Exception ex) {
                log.warn("外部通道派发失败（已忽略，不影响站内通知）: userId={}, err={}", userId, ex.getMessage());
            }
            return true;
        } catch (Exception ex) {
            log.warn("站内通知发送失败（已忽略，不阻断主流程）: userId={}, type={}, title={}, err={}",
                    userId, type, title, ex.getMessage());
            return false;
        }
    }

    /**
     * @deprecated 使用 {@link #send(Long, NotificationType, String, String, Long)}。
     * 字符串类型兼容入口：非法/空类型按 SYSTEM 兜底。
     */
    @Deprecated
    public void notify(Long userId, String type, String title, String content, Long bizId) {
        NotificationType t = NotificationType.fromCode(type);
        send(userId, t == null ? NotificationType.SYSTEM : t, title, content, bizId);
    }

    /** @deprecated 使用 {@link #sendBatch(Collection, NotificationType, String, String, Long)}。 */
    @Deprecated
    public void notifyAll(List<Long> userIds, String type, String title, String content, Long bizId) {
        NotificationType t = NotificationType.fromCode(type);
        sendBatch(userIds, t == null ? NotificationType.SYSTEM : t, title, content, bizId);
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
            if (!NotificationType.isValid(t)) {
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

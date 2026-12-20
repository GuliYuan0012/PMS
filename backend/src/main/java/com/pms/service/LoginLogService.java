package com.pms.service;

import com.pms.common.BizException;
import com.pms.common.SensitiveMasker;
import com.pms.common.ErrorCode;
import com.pms.security.ClientIpResolver;
import jakarta.servlet.http.HttpServletRequest;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * 登录日志：成功/失败/锁定都记录（只记用户名/手机号，绝不记录密码）；
 * IP 由 {@link ClientIpResolver} 解析（仅可信代理才信 X-Forwarded-For）；写入失败不影响登录。
 */
@Service
public class LoginLogService {

    private static final Logger log = LoggerFactory.getLogger(LoginLogService.class);
    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final JdbcTemplate jdbc;
    private final ClientIpResolver ipResolver;
    /** 独立事务：登录失败/锁定会使登录事务回滚，登录日志仍需落库 */
    private final TransactionTemplate tx;

    public LoginLogService(JdbcTemplate jdbc, ClientIpResolver ipResolver, PlatformTransactionManager txManager) {
        this.jdbc = jdbc;
        this.ipResolver = ipResolver;
        this.tx = new TransactionTemplate(txManager);
        this.tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /** 记录一次登录结果；任何异常只记 warn，不影响登录主流程。 */
    public void record(Long userId, String phone, String result, String reason) {
        try {
            String ip = "unknown";
            String ua = "";
            ServletRequestAttributes attrs = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
            if (attrs != null) {
                HttpServletRequest req = attrs.getRequest();
                ip = ipResolver.resolve(req);
                String h = req.getHeader("User-Agent");
                ua = h == null ? "" : h;
            }
            final String fIp = ip;
            final String fUa = ua;
            tx.executeWithoutResult(status -> jdbc.update(
                    "insert into login_log (user_id, phone, ip, user_agent, result, reason) values (?, ?, ?, ?, ?, ?)",
                    userId, truncate(phone, 20), truncate(fIp, 64), truncate(fUa, 500), result, truncate(reason, 200)));
        } catch (Exception ex) {
            log.warn("写登录日志失败（已忽略，不影响登录）: phone={}, result={}, err={}",
                    phone, result, ex.getMessage());
        }
    }

    // ---------------- 查询 ----------------

    @Transactional(readOnly = true)
    public Map<String, Object> page(String phone, String result, Long userId, String ip,
                                    String startDate, String endDate, int page, int pageSize) {
        StringBuilder where = new StringBuilder(" where 1=1");
        List<Object> args = filterWhere(where, phone, result, userId, ip, startDate, endDate);
        Long total = jdbc.queryForObject("select count(*) from login_log l" + where, Long.class, args.toArray());
        int p = Math.max(page, 1);
        int size = Math.min(Math.max(pageSize, 1), 100);
        List<Object> listArgs = new ArrayList<>(args);
        listArgs.add(size);
        listArgs.add((p - 1) * size);
        List<Map<String, Object>> list = jdbc.queryForList(
                "select l.id, l.user_id, u.real_name, l.phone, l.ip, l.user_agent, l.result, l.reason, l.created_at "
                        + "from login_log l left join sys_user u on u.id = l.user_id"
                        + where + " order by l.id desc limit ? offset ?", listArgs.toArray());
        Map<String, Object> out = new LinkedHashMap<>();
        SensitiveMasker.maskRows(list, "phone");
        out.put("list", list);
        out.put("total", total == null ? 0 : total);
        return out;
    }

    @Transactional(readOnly = true)
    public List<String[]> exportRows(String phone, String result, Long userId, String ip,
                                     String startDate, String endDate, int offset, int limit) {
        StringBuilder where = new StringBuilder(" where 1=1");
        List<Object> args = filterWhere(where, phone, result, userId, ip, startDate, endDate);
        args.add(limit);
        args.add(offset);
        return jdbc.query(
                "select l.id, l.user_id, u.real_name, l.phone, l.ip, l.user_agent, l.result, l.reason, l.created_at "
                        + "from login_log l left join sys_user u on u.id = l.user_id"
                        + where + " order by l.id desc limit ? offset ?",
                (rs, i) -> new String[]{
                        String.valueOf(rs.getLong("id")),
                        rs.getObject("user_id") == null ? "" : String.valueOf(rs.getLong("user_id")),
                        SensitiveMasker.phone(nvl(rs.getString("phone"))),
                        nvl(rs.getString("real_name")),
                        nvl(rs.getString("ip")),
                        nvl(rs.getString("user_agent")),
                        resultLabel(rs.getString("result")),
                        nvl(rs.getString("reason")),
                        rs.getTimestamp("created_at") == null ? ""
                                : rs.getTimestamp("created_at").toLocalDateTime().format(DT)
                }, args.toArray());
    }

    private List<Object> filterWhere(StringBuilder where, String phone, String result, Long userId, String ip,
                                     String startDate, String endDate) {
        List<Object> args = new ArrayList<>();
        if (phone != null && !phone.isBlank()) {
            where.append(" and l.phone like ?");
            args.add("%" + phone.trim() + "%");
        }
        if (result != null && !result.isBlank()) {
            String r = result.trim().toUpperCase();
            if (!r.equals("SUCCESS") && !r.equals("FAIL") && !r.equals("LOCKED")) {
                throw new BizException(ErrorCode.PARAM_INVALID, "登录结果只能是 SUCCESS / FAIL / LOCKED");
            }
            where.append(" and l.result = ?");
            args.add(r);
        }
        if (userId != null) {
            where.append(" and l.user_id = ?");
            args.add(userId);
        }
        if (ip != null && !ip.isBlank()) {
            where.append(" and l.ip like ?");
            args.add("%" + ip.trim() + "%");
        }
        if (startDate != null && !startDate.isBlank()) {
            where.append(" and l.created_at >= ?");
            args.add(parseDate(startDate) + " 00:00:00");
        }
        if (endDate != null && !endDate.isBlank()) {
            where.append(" and l.created_at <= ?");
            args.add(parseDate(endDate) + " 23:59:59");
        }
        return args;
    }

    private String parseDate(String text) {
        try {
            return LocalDate.parse(text.trim()).toString();
        } catch (Exception e) {
            throw new BizException(ErrorCode.PARAM_INVALID, "日期格式应为 yyyy-MM-dd：" + text);
        }
    }

    private String resultLabel(String result) {
        if ("SUCCESS".equals(result)) {
            return "成功";
        }
        if ("FAIL".equals(result)) {
            return "失败";
        }
        if ("LOCKED".equals(result)) {
            return "锁定";
        }
        return nvl(result);
    }

    private String truncate(String s, int max) {
        if (s == null) {
            return null;
        }
        return s.length() > max ? s.substring(0, max) : s;
    }

    private String nvl(String s) {
        return s == null ? "" : s;
    }
}

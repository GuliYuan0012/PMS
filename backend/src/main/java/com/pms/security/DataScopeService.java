package com.pms.security;

import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

/**
 * 数据范围：物业员工（STAFF）只能看所属小区的数据，ADMIN 看全部。
 *
 * <p>小区来自 {@code sys_user.project_id}（V18 新增）。住户不走这里的过滤，
 * 而是在各自查询里按「本人 / 本人房屋」限制。
 */
@Service
public class DataScopeService {

    private final JdbcTemplate jdbc;

    public DataScopeService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** 当前登录用户的小区范围；null 表示不限制。 */
    public Long currentProjectScope() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof UserPrincipal principal)) {
            return null;
        }
        if (!"STAFF".equals(principal.role())) {
            // ADMIN 看全部；RESIDENT 由业务查询按本人数据过滤
            return null;
        }
        List<Long> rows = jdbc.query(
                "select project_id from sys_user where id = ?",
                (rs, i) -> {
                    long v = rs.getLong(1);
                    return rs.wasNull() ? null : v;
                },
                principal.userId());
        return rows.isEmpty() ? null : rows.get(0);
    }

    /** 把请求的小区参数收敛到员工范围：员工强制本人小区，超管用请求值。 */
    public Long resolveProjectFilter(Long requested) {
        Long scope = currentProjectScope();
        return scope != null ? scope : requested;
    }
}
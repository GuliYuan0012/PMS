package com.pms.security;

import com.pms.service.ConfigService;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

/**
 * 统一数据范围入口（小区隔离）。
 *
 * <ul>
 *   <li>STAFF：强制按 {@code sys_user.project_id} 隔离（查/写都只能本小区）</li>
 *   <li>ADMIN：默认看全部；{@code sys_config.security.datascope.admin-filtered=true} 时按所属小区强制隔离（未绑定小区则不强制）</li>
 *   <li>RESIDENT：不在此处过滤，由业务查询按本人/本人房屋限制</li>
 * </ul>
 *
 * <p>请求级范围由 {@link DataScopeInterceptor} 结合 {@link DataScope} 注解写入 {@link DataScopeContext}；
 * 非 Web 调用（定时任务、测试）自动回退按当前登录人计算。
 * 所有查询统一使用 {@link #appendProjectScope(StringBuilder, String, List)} 拼接小区条件。
 */
@Service
public class DataScopeService {

    public static final String ADMIN_FILTER_KEY = "security.datascope.admin-filtered";

    private final JdbcTemplate jdbc;
    private final ConfigService configService;

    public DataScopeService(JdbcTemplate jdbc, ConfigService configService) {
        this.jdbc = jdbc;
        this.configService = configService;
    }

    /** 当前数据范围对应的小区；null 表示不限制。 */
    public Long currentProjectScope() {
        DataScopeContext.ScopeInfo ctx = DataScopeContext.get();
        if (ctx != null) {
            return ctx.scope();
        }
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof UserPrincipal principal)) {
            return null;
        }
        return scopeOf(principal);
    }

    /** 按登录人角色计算范围（不读请求上下文，供拦截器解析请求范围使用）。 */
    public Long scopeOf(UserPrincipal principal) {
        if (principal == null) {
            return null;
        }
        if ("STAFF".equals(principal.role())) {
            return userProject(principal.userId());
        }
        if ("ADMIN".equals(principal.role())) {
            boolean filtered = configService.getBoolean(ADMIN_FILTER_KEY, false);
            return filtered ? userProject(principal.userId()) : null;
        }
        // RESIDENT 等由业务查询按本人数据过滤
        return null;
    }

    private Long userProject(Long userId) {
        List<Long> rows = jdbc.query(
                "select project_id from sys_user where id = ?",
                (rs, i) -> {
                    long v = rs.getLong(1);
                    return rs.wasNull() ? null : v;
                },
                userId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    /** 把请求的小区参数收敛到当前范围：员工强制本人小区，超管用请求值（开启强制过滤后按所属小区）。 */
    public Long resolveProjectFilter(Long requested) {
        Long scope = currentProjectScope();
        if (scope != null) {
            return scope;
        }
        if (DataScopeContext.get() != null) {
            return DataScopeContext.get().requestedProjectId() != null
                    ? DataScopeContext.get().requestedProjectId() : requested;
        }
        return requested;
    }

    /**
     * 统一的小区过滤拼接入口：有范围时追加 {@code and <projectColumn> = ?} 并把值加入 args。
     * 各查询不允许再各自拼接 project_id 条件。
     */
    public void appendProjectScope(StringBuilder sql, String projectColumn, List<Object> args) {
        Long scope = currentProjectScope();
        if (scope != null) {
            sql.append(" and ").append(projectColumn).append(" = ?");
            args.add(scope);
        }
    }

    /**
     * 统一过滤入口（带请求参数兜底）：有强制范围时按范围过滤；无强制范围（如默认超管）时按请求的 projectId 过滤。
     */
    public void appendProjectScopeOrRequest(StringBuilder sql, String projectColumn, Long requestedProjectId,
                                            List<Object> args) {
        Long scope = currentProjectScope();
        Long pid = scope != null ? scope : requestedProjectId;
        if (pid != null) {
            sql.append(" and ").append(projectColumn).append(" = ?");
            args.add(pid);
        }
    }

    /** 写操作/明细访问前的归属校验：目标小区是否在当前范围内。 */
    public boolean isWithinScope(Long projectId) {
        Long scope = currentProjectScope();
        return scope == null || scope.equals(projectId);
    }
}

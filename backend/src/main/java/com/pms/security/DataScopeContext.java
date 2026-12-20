package com.pms.security;

/**
 * 数据范围上下文（ThreadLocal）：由 Web 拦截器（或服务层 @DataScope 切面）设置，
 * 让同一次请求内的所有查询共用同一个已解析的小区范围。
 */
public final class DataScopeContext {

    public record ScopeInfo(Long scope, Long requestedProjectId, String role) {
    }

    private static final ThreadLocal<ScopeInfo> HOLDER = new ThreadLocal<>();

    private DataScopeContext() {
    }

    public static void set(ScopeInfo info) {
        HOLDER.set(info);
    }

    public static ScopeInfo get() {
        return HOLDER.get();
    }

    public static void clear() {
        HOLDER.remove();
    }
}

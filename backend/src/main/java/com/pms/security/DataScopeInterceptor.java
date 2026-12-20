package com.pms.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 数据范围拦截器：对标注 @DataScope 的 Controller/方法，在请求进入时解析当前用户的小区范围
 * 与请求参数 projectId 写入 {@link DataScopeContext}；请求结束后清理，避免线程复用串范围。
 */
public class DataScopeInterceptor implements HandlerInterceptor {

    private final DataScopeService dataScopeService;

    public DataScopeInterceptor(DataScopeService dataScopeService) {
        this.dataScopeService = dataScopeService;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        DataScopeContext.clear();
        if (!(handler instanceof HandlerMethod hm)) {
            return true;
        }
        DataScope annotation = hm.getMethodAnnotation(DataScope.class);
        if (annotation == null) {
            annotation = hm.getBeanType().getAnnotation(DataScope.class);
        }
        if (annotation == null) {
            return true;
        }
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof UserPrincipal principal) {
            Long scope = dataScopeService.scopeOf(principal);
            Long requested = parseLong(request.getParameter(annotation.projectParam()));
            DataScopeContext.set(new DataScopeContext.ScopeInfo(scope, requested, principal.role()));
        }
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response,
                                Object handler, Exception ex) {
        DataScopeContext.clear();
    }

    private Long parseLong(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Long.valueOf(value.trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}

package com.pms.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * SPA 前端路由兜底：让 Vue Router 的 history 模式刷新不 404。
 *
 * <p>用 Filter 而不是 Controller，是因为 Controller 的路径通配（`/**​/{path}`）无法排除
 * `/api/**`，会把不存在的接口错误地转发成首页。Filter 能拿到完整 URI，排除更准确。
 *
 * <p>规则：只处理 GET、只处理"浏览器要 HTML"的请求、只处理不含点号的路径；
 * `/api`、`/uploads`、`/actuator` 一律放行给后续链路。
 */
@Component
@Order(Ordered.LOWEST_PRECEDENCE - 10)
public class SpaForwardFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String uri = request.getRequestURI();
        boolean backendPath = uri.startsWith("/api/") || uri.equals("/api")
                || uri.startsWith("/uploads/") || uri.startsWith("/actuator");
        boolean looksLikeAsset = uri.contains(".");
        if ("GET".equalsIgnoreCase(request.getMethod()) && !backendPath && !looksLikeAsset) {
            request.getRequestDispatcher("/index.html").forward(request, response);
            return;
        }
        chain.doFilter(request, response);
    }
}
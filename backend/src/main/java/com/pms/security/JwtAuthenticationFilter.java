package com.pms.security;

import com.pms.repository.RolePermissionRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import com.pms.repository.SysUserRepository;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * 每个请求解析一次 Bearer 令牌，把用户与权限点写入 SecurityContext。
 *
 * <p>令牌无效/缺失时不抛异常，直接放行给后续的授权规则（最终由 401 兜底），
 * 避免在过滤器里写业务响应。
 */
@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final String HEADER = "Authorization";
    private static final String PREFIX = "Bearer ";

    private final JwtTokenProvider tokenProvider;
    private final RolePermissionRepository permissionRepository;
    private final SysUserRepository userRepository;

    public JwtAuthenticationFilter(JwtTokenProvider tokenProvider,
                                   RolePermissionRepository permissionRepository,
                                   SysUserRepository userRepository) {
        this.tokenProvider = tokenProvider;
        this.permissionRepository = permissionRepository;
        this.userRepository = userRepository;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String header = request.getHeader(HEADER);
        if (header != null && header.startsWith(PREFIX)) {
            String token = header.substring(PREFIX.length()).trim();
            UserPrincipal principal = tokenProvider.parse(token);
            if (principal != null && SecurityContextHolder.getContext().getAuthentication() == null) {
                // 账号被禁用/锁定后旧令牌立即失效，否则最长还能用 2 小时
                boolean active = userRepository.findById(principal.userId())
                        .map(u -> "ACTIVE".equals(u.getStatus()))
                        .orElse(false);
                if (!active) {
                    filterChain.doFilter(request, response);
                    return;
                }
                List<SimpleGrantedAuthority> authorities = permissionRepository
                        .findCodesByRole(principal.role())
                        .stream()
                        .map(SimpleGrantedAuthority::new)
                        .toList();
                UsernamePasswordAuthenticationToken auth =
                        new UsernamePasswordAuthenticationToken(principal, null, authorities);
                auth.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                SecurityContextHolder.getContext().setAuthentication(auth);
            }
        }
        filterChain.doFilter(request, response);
    }
}

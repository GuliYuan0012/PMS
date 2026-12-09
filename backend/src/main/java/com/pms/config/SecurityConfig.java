package com.pms.config;

import com.pms.security.JwtAuthenticationFilter;
import com.pms.security.RestAccessDeniedHandler;
import com.pms.security.RestAuthenticationEntryPoint;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpMethod;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

/**
 * 安全配置：无状态 JWT + 方法级权限。
 *
 * <ul>
 *   <li>关闭 session、表单登录、HTTP Basic</li>
 *   <li>开启 {@code @EnableMethodSecurity}，接口用 {@code @PreAuthorize} 声明权限点</li>
 *   <li>401 / 403 由自定义 Handler 返回统一结构（code=1002 / 1003）</li>
 * </ul>
 *
 * <p>数据级归属校验不放这里，放 Service 层（见 {@code OwnershipChecker}）。
 */
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final RestAuthenticationEntryPoint authenticationEntryPoint;
    private final RestAccessDeniedHandler accessDeniedHandler;

    public SecurityConfig(JwtAuthenticationFilter jwtAuthenticationFilter,
                          RestAuthenticationEntryPoint authenticationEntryPoint,
                          RestAccessDeniedHandler accessDeniedHandler) {
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
        this.authenticationEntryPoint = authenticationEntryPoint;
        this.accessDeniedHandler = accessDeniedHandler;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)
                .headers(h -> h
                        .contentTypeOptions(org.springframework.security.config.Customizer.withDefaults())
                        .frameOptions(f -> f.deny())
                        .xssProtection(org.springframework.security.config.Customizer.withDefaults())
                        .httpStrictTransportSecurity(hsts -> hsts.includeSubDomains(true).maxAgeInSeconds(31536000))
                        .contentSecurityPolicy(csp -> csp.policyDirectives(
                                "default-src 'self'; img-src 'self' data:; style-src 'self' 'unsafe-inline'; script-src 'self'")))
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(
                                "/api/health",
                                "/api/auth/register",
                                "/api/auth/login",
                                "/api/payments/callback",
                                "/uploads/**").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/workers/*/reviews").permitAll()
                        // 前端路由（非 /api、非静态资源）放行，交给 SpaForwardFilter 转发 index.html
                        .requestMatchers(request -> "GET".equals(request.getMethod())
                                && !request.getRequestURI().startsWith("/api")
                                && !request.getRequestURI().startsWith("/uploads")
                                && !request.getRequestURI().startsWith("/actuator")).permitAll()
                        .anyRequest().authenticated())
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint(authenticationEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler))
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class)
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable);
        return http.build();
    }

    /** 密码加密：统一 BCrypt，禁止明文或 MD5。 */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(10);
    }
}

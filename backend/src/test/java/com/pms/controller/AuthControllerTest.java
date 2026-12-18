package com.pms.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.pms.dto.request.LoginRequest;
import com.pms.dto.response.LoginResponse;
import com.pms.dto.response.UserInfoResponse;
import com.pms.service.AuthService;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import com.pms.repository.RolePermissionRepository;
import com.pms.security.JwtTokenProvider;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * 认证接口的 Web 层测试：只验证路由、校验与返回结构，业务逻辑由 Service 测试覆盖。
 */
@WebMvcTest(controllers = AuthController.class)
@AutoConfigureMockMvc(addFilters = false)
class AuthControllerTest {

    @Autowired
    private MockMvc mockMvc;

    // JwtAuthenticationFilter 是 Filter 组件，MVC 切片会加载它，需提供其依赖的替身
    @MockitoBean
    private JwtTokenProvider jwtTokenProvider;

    @MockitoBean
    private com.pms.security.UserStatusCache userStatusCache;

    @MockitoBean
    private RolePermissionRepository rolePermissionRepository;

    @MockitoBean
    private AuthService authService;

    @Test
    @DisplayName("注册：学号格式不合法返回 40001")
    void registerRejectsInvalidPhone() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"phone":"123","realName":"测试","password":"abc12345"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
    }

    @Test
    @DisplayName("注册：密码不含数字时返回 40001")
    void registerRejectsWeakPassword() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"phone":"2024001","realName":"测试","password":"abcdefgh"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
    }

    @Test
    @DisplayName("登录：成功返回 code=0 与令牌")
    void loginReturnsToken() throws Exception {
        when(authService.login(any(LoginRequest.class))).thenReturn(new LoginResponse(
                "jwt-token", "Bearer", 7200L,
                new UserInfoResponse(1L, "2024001", "测试住户", "RESIDENT", "RESIDENT", "ACTIVE",
                        List.of("auth:login", "bill:read"))));

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"phone":"2024001","password":"abc12345"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.token").value("jwt-token"))
                .andExpect(jsonPath("$.data.user.permissions").isArray());
    }

}

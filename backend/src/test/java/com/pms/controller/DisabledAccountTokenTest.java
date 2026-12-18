package com.pms.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.pms.security.JwtTokenProvider;
import com.pms.security.UserPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/** JWT 账号状态校验 + 缓存失效：禁用后旧令牌 401，启用后恢复。 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@TestPropertySource(properties = "app.upload-dir=target/test-uploads")
class DisabledAccountTokenTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenProvider tokenProvider;
    @Autowired private JdbcTemplate jdbc;

    private String adminToken;

    @BeforeEach
    void setUp() {
        jdbc.update("INSERT IGNORE INTO permissions (code, module, action, description) VALUES "
                + "('auth:me','auth','me','查看自己'),"
                + "('user:read','user','read','查看用户'),"
                + "('user:disable','user','disable','禁用用户')");
        jdbc.update("INSERT IGNORE INTO role_permissions (role, permission_code) VALUES "
                + "('RESIDENT','auth:me'),('ADMIN','user:read'),('ADMIN','user:disable')");
        adminToken = "Bearer " + tokenProvider.createToken(
                new UserPrincipal(9060L, "13900009060", "ADMIN", null));
    }

    private void seedUser(long id, String status) {
        jdbc.update("INSERT INTO sys_user (id, phone, password, real_name, user_type, status, created_at) "
                        + "VALUES (?, ?, 'x', ?, 'RESIDENT', ?, NOW()) "
                        + "ON DUPLICATE KEY UPDATE status = VALUES(status)",
                id, "1390000" + id, "状态测试" + id, status);
    }

    private String tokenFor(long id) {
        return "Bearer " + tokenProvider.createToken(
                new UserPrincipal(id, "1390000" + id, "RESIDENT", null));
    }

    @Test
    @DisplayName("禁用账号的旧 token 访问受保护接口 → 401 + 业务码 1002")
    void disabledTokenRejected() throws Exception {
        seedUser(840L, "DISABLED");

        mockMvc.perform(get("/api/auth/me").header("Authorization", tokenFor(840L)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(1002))
                .andExpect(jsonPath("$.message").value(
                        org.hamcrest.Matchers.containsString("禁用")));
    }

    @Test
    @DisplayName("启用账号可正常访问")
    void activeTokenWorks() throws Exception {
        seedUser(841L, "ACTIVE");

        mockMvc.perform(get("/api/auth/me").header("Authorization", tokenFor(841L)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
    }

    @Test
    @DisplayName("管理员禁用账号后缓存失效：同一令牌立即 401；重新启用后恢复 200")
    void disablingEvictsCacheAndReenablingRestores() throws Exception {
        seedUser(842L, "ACTIVE");
        String token = tokenFor(842L);

        // 1) 首次访问成功，并把 ACTIVE 写入缓存
        mockMvc.perform(get("/api/auth/me").header("Authorization", token))
                .andExpect(status().isOk());

        // 2) 管理员禁用（用户管理接口里会清除缓存）
        mockMvc.perform(patch("/api/admin/users/842/status")
                        .header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"DISABLED\"}"))
                .andExpect(status().isOk());

        // 3) 同一 token 立即被拦截（证明缓存已失效）
        mockMvc.perform(get("/api/auth/me").header("Authorization", token))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(1002));

        // 4) 重新启用后恢复
        mockMvc.perform(patch("/api/admin/users/842/status")
                        .header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"ACTIVE\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/auth/me").header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
    }
}

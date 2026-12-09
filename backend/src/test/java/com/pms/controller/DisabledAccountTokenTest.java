package com.pms.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.pms.security.JwtTokenProvider;
import com.pms.security.UserPrincipal;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/** 账号被禁用后，旧令牌必须立即失效。 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@TestPropertySource(properties = "app.upload-dir=target/test-uploads")
class DisabledAccountTokenTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenProvider tokenProvider;
    @Autowired private JdbcTemplate jdbc;

    @org.junit.jupiter.api.BeforeEach
    void seedPermission() {
        jdbc.update("INSERT IGNORE INTO permissions (code, module, action, description) VALUES "
                + "('auth:me','auth','me','view self')");
        jdbc.update("INSERT IGNORE INTO role_permissions (role, permission_code) VALUES ('RESIDENT','auth:me')");
    }

    private String tokenFor(long id, String status) {
        jdbc.update("INSERT INTO sys_user (id, phone, password, real_name, user_type, status, created_at) "
                + "VALUES (?, ?, 'x', '状态测试', 'RESIDENT', ?, NOW()) "
                + "ON DUPLICATE KEY UPDATE status = VALUES(status)",
                id, "1390000" + id, status);
        return "Bearer " + tokenProvider.createToken(new UserPrincipal(id, "1390000" + id, "RESIDENT", null));
    }

    @Test
    @DisplayName("ACTIVE 账号的令牌可以访问")
    void activeTokenWorks() throws Exception {
        String token = tokenFor(840L, "ACTIVE");
        mockMvc.perform(get("/api/auth/me").header("Authorization", token))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("禁用账号的旧令牌访问被拒（401）")
    void disabledTokenRejected() throws Exception {
        String token = tokenFor(841L, "DISABLED");
        mockMvc.perform(get("/api/auth/me").header("Authorization", token))
                .andExpect(status().isUnauthorized());
    }
}
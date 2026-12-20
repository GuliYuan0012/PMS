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

/** 用户管理：列表、禁用（写审计）、越权。 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@TestPropertySource(properties = "app.upload-dir=target/test-uploads")
class AdminUserApiTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenProvider tokenProvider;
    @Autowired private JdbcTemplate jdbc;

    private String admin;
    private String resident;

    @BeforeEach
    void setUp() {
        jdbc.update("INSERT IGNORE INTO permissions (code, module, action, description) VALUES "
                + "('user:read','user','read','查看用户'),"
                + "('user:disable','user','disable','禁用用户')");
        jdbc.update("INSERT IGNORE INTO role_permissions (role, permission_code) VALUES "
                + "('ADMIN','user:read'),('ADMIN','user:disable')");
        jdbc.update("INSERT IGNORE INTO sys_user (id, phone, password, real_name, user_type, status, created_at) "
                + "VALUES (801,'13900008801','x','待禁用用户','RESIDENT','ACTIVE',NOW())");

        admin = "Bearer " + tokenProvider.createToken(new UserPrincipal(9010L, "13900009010", "ADMIN", null));
        resident = "Bearer " + tokenProvider.createToken(new UserPrincipal(801L, "13900008801", "RESIDENT", null));
    }

    @Test
    @DisplayName("用户列表：超管可查，且不返回密码")
    void listOk() throws Exception {
        mockMvc.perform(get("/api/admin/users").param("keyword", "13900008801").header("Authorization", admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.list").isArray())
                .andExpect(jsonPath("$.data.list[0].phone").value("139****8801"))
                .andExpect(jsonPath("$.data.list[0].password").doesNotExist());
    }

    @Test
    @DisplayName("禁用用户：成功并写审计日志")
    void disableWritesAudit() throws Exception {
        mockMvc.perform(patch("/api/admin/users/801/status")
                        .header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"DISABLED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("DISABLED"));

        Integer n = jdbc.queryForObject(
                "SELECT COUNT(*) FROM audit_logs WHERE action='USER_STATUS_UPDATE'", Integer.class);
        org.assertj.core.api.Assertions.assertThat(n).isEqualTo(1);
    }

    @Test
    @DisplayName("住户访问用户管理 → 403 / 1003")
    void residentForbidden() throws Exception {
        mockMvc.perform(get("/api/admin/users").header("Authorization", resident))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));
    }
}
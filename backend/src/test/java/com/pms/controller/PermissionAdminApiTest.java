package com.pms.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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

/** 权限配置：矩阵查询、覆盖更新、非法权限点、越权。 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@TestPropertySource(properties = "app.upload-dir=target/test-uploads")
class PermissionAdminApiTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenProvider tokenProvider;
    @Autowired private JdbcTemplate jdbc;

    private String admin;
    private String resident;

    @BeforeEach
    void setUp() {
        jdbc.update("INSERT IGNORE INTO permissions (code, module, action, description) VALUES "
                + "('role:assign','role','assign','配置角色权限'),"
                + "('order:submit','order','submit','提交报修')");
        jdbc.update("INSERT IGNORE INTO role_permissions (role, permission_code) VALUES ('ADMIN','role:assign')");
        admin = "Bearer " + tokenProvider.createToken(new UserPrincipal(9020L, "13900009020", "ADMIN", null));
        resident = "Bearer " + tokenProvider.createToken(new UserPrincipal(9021L, "13900009021", "RESIDENT", null));
    }

    @Test
    @DisplayName("权限矩阵：返回权限点与各角色已授予集合")
    void matrixOk() throws Exception {
        mockMvc.perform(get("/api/admin/permissions").header("Authorization", admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.permissions").isArray())
                .andExpect(jsonPath("$.data.granted.RESIDENT").isArray());
    }

    @Test
    @DisplayName("更新角色权限：覆盖写入并写审计")
    void updateRole() throws Exception {
        mockMvc.perform(put("/api/admin/permissions/STAFF")
                        .header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"codes\":[\"order:submit\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM audit_logs WHERE action='PERMISSION_UPDATE'", Integer.class);
        org.assertj.core.api.Assertions.assertThat(n).isEqualTo(1);
    }

    @Test
    @DisplayName("非法权限点 → 400 / 40001")
    void invalidCode() throws Exception {
        mockMvc.perform(put("/api/admin/permissions/STAFF")
                        .header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"codes\":[\"not:exists\"]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
    }

    @Test
    @DisplayName("住户访问权限配置 → 403 / 1003")
    void residentForbidden() throws Exception {
        mockMvc.perform(get("/api/admin/permissions").header("Authorization", resident))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));
    }
}
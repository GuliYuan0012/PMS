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

/** 排名配置管理：越权与参数校验。 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@TestPropertySource(properties = "app.upload-dir=target/test-uploads")
class RankingConfigApiTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenProvider tokenProvider;
    @Autowired private JdbcTemplate jdbc;

    private String resident;
    private String staff;
    private String admin;

    private static final String VALID_BODY = """
            {"rating":0.3,"sample":0.2,"completion":0.2,"speed":0.15,"reputation":0.15}
            """;

    @BeforeEach
    void setUp() {
        resident = "Bearer " + tokenProvider.createToken(new UserPrincipal(951L, "9500001", "RESIDENT", null));
        staff = "Bearer " + tokenProvider.createToken(new UserPrincipal(952L, "9500002", "STAFF", "MANAGER"));
        admin = "Bearer " + tokenProvider.createToken(new UserPrincipal(953L, "9500003", "ADMIN", null));
    }

    @Test
    @DisplayName("住户修改排名配置 → 403 + 1003")
    void residentCannotUpdate() throws Exception {
        mockMvc.perform(put("/api/admin/ranking-config")
                        .header("Authorization", resident)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_BODY))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));
    }

    @Test
    @DisplayName("物业管理员修改排名配置 → 403 + 1003")
    void staffCannotUpdate() throws Exception {
        mockMvc.perform(put("/api/admin/ranking-config")
                        .header("Authorization", staff)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_BODY))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));
    }

    @Test
    @DisplayName("超管修改：成功、写审计日志、更新配置")
    void adminCanUpdate() throws Exception {
        mockMvc.perform(put("/api/admin/ranking-config")
                        .header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        Integer audit = jdbc.queryForObject(
                "SELECT COUNT(*) FROM audit_logs WHERE action = 'RANKING_CONFIG_UPDATE'", Integer.class);
        org.assertj.core.api.Assertions.assertThat(audit).isEqualTo(1);

        String value = jdbc.queryForObject(
                "SELECT config_value FROM ranking_config WHERE config_key = 'weight.dim.rating'", String.class);
        org.assertj.core.api.Assertions.assertThat(value).isEqualTo("0.3");
    }

    @Test
    @DisplayName("权重和不为 1 → 400 + 40001")
    void invalidSumRejected() throws Exception {
        mockMvc.perform(put("/api/admin/ranking-config")
                        .header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"rating":0.3,"sample":0.2,"completion":0.2,"speed":0.1,"reputation":0.1}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
    }

    @Test
    @DisplayName("管理员可查看配置")
    void staffCanRead() throws Exception {
        mockMvc.perform(get("/api/admin/ranking-config").header("Authorization", staff))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data['weight.dim.rating']").exists());
    }
}
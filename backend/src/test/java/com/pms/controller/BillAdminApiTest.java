package com.pms.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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

/** 批量出账：金额计算、幂等、参数校验、越权。 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@TestPropertySource(properties = "app.upload-dir=target/test-uploads")
class BillAdminApiTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenProvider tokenProvider;
    @Autowired private JdbcTemplate jdbc;

    private String staff;
    private String resident;
    private long feeItemId;

    @BeforeEach
    void setUp() {
        jdbc.update("INSERT IGNORE INTO permissions (code, module, action, description) VALUES "
                + "('bill:generate','bill','generate','生成账单'),('bill:read_all','bill','read_all','查看全部账单')");
        jdbc.update("INSERT IGNORE INTO role_permissions (role, permission_code) VALUES "
                + "('STAFF','bill:generate'),('STAFF','bill:read_all')");

        jdbc.update("INSERT IGNORE INTO house (id, building_no, unit_no, room_no, area, status) "
                + "VALUES (820,'8','8','801',100.00,'NORMAL')");
        jdbc.update("INSERT IGNORE INTO resident (house_id, user_id, role, status, start_date) "
                + "VALUES (820, 820, 'OWNER', 'ACTIVE', '2025-01-01')");
        jdbc.update("INSERT INTO fee_item (name, charge_type, unit_price_fen, enabled) VALUES ('物业费', 'AREA', 200, 1)");
        feeItemId = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);

        staff = "Bearer " + tokenProvider.createToken(new UserPrincipal(9040L, "13900009040", "STAFF", "FINANCE"));
        resident = "Bearer " + tokenProvider.createToken(new UserPrincipal(820L, "13900008820", "RESIDENT", null));
    }

    @Test
    @DisplayName("按面积出账：金额 = 面积 × 单价，重复执行跳过")
    void generateByArea() throws Exception {
        String body = "{\"period\":\"2027-01\",\"feeItemId\":" + feeItemId + "}";

        mockMvc.perform(post("/api/admin/bills/generate")
                        .header("Authorization", staff)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.inserted").value(1))
                .andExpect(jsonPath("$.data.skipped").value(0));

        Long amount = jdbc.queryForObject(
                "SELECT amount_fen FROM bill WHERE house_id = 820 AND period = '2027-01'", Long.class);
        org.assertj.core.api.Assertions.assertThat(amount).isEqualTo(20000L); // 100㎡ × 200分

        mockMvc.perform(post("/api/admin/bills/generate")
                        .header("Authorization", staff)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.inserted").value(0))
                .andExpect(jsonPath("$.data.skipped").value(1));
    }

    @Test
    @DisplayName("账期格式错误 → 400 / 40001")
    void invalidPeriod() throws Exception {
        mockMvc.perform(post("/api/admin/bills/generate")
                        .header("Authorization", staff)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"period\":\"2027-13\",\"feeItemId\":" + feeItemId + "}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
    }

    @Test
    @DisplayName("账单列表可查询")
    void listBills() throws Exception {
        mockMvc.perform(get("/api/admin/bills?period=2027-01").header("Authorization", staff))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.list").isArray());
    }

    @Test
    @DisplayName("住户出账 → 403 / 1003")
    void residentForbidden() throws Exception {
        mockMvc.perform(post("/api/admin/bills/generate")
                        .header("Authorization", resident)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"period\":\"2027-02\",\"feeItemId\":" + feeItemId + "}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));
    }
}
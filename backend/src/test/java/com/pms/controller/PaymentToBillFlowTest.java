package com.pms.controller;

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

/**
 * 缴费闭环（按状态机正确顺序）：
 * 住户下单 PENDING → 员工确认收款 SUCCESS（账单转 PAID）→ 住户确认完成 COMPLETED。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@TestPropertySource(properties = "app.upload-dir=target/test-uploads")
class PaymentToBillFlowTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenProvider tokenProvider;
    @Autowired private JdbcTemplate jdbc;

    private String resident;
    private String staff;
    private long billId;

    @BeforeEach
    void setUp() {
        jdbc.update("INSERT IGNORE INTO permissions (code, module, action, description) VALUES "
                + "('bill:pay','bill','pay','缴费'),('bill:collect','bill','collect','收款确认')");
        jdbc.update("INSERT IGNORE INTO role_permissions (role, permission_code) VALUES "
                + "('RESIDENT','bill:pay'),('STAFF','bill:collect')");
        jdbc.update("INSERT IGNORE INTO house (id, building_no, unit_no, room_no, area, status) "
                + "VALUES (830,'8','3','830',80.00,'NORMAL')");
        jdbc.update("INSERT IGNORE INTO resident (house_id, user_id, role, status, start_date) "
                + "VALUES (830, 830, 'OWNER', 'ACTIVE', '2025-01-01')");
        jdbc.update("""
                INSERT INTO bill (house_id, fee_item_id, `period`, amount_fen, paid_fen, snapshot_area,
                                  snapshot_price_fen, due_date, status)
                VALUES (830, 1, '2028-01', 10000, 0, 80.00, 125, '2028-01-31', 'PENDING')
                """);
        billId = jdbc.queryForObject(
                "SELECT id FROM bill WHERE house_id = 830 AND `period` = '2028-01'", Long.class);

        resident = "Bearer " + tokenProvider.createToken(new UserPrincipal(830L, "13900008830", "RESIDENT", null));
        staff = "Bearer " + tokenProvider.createToken(new UserPrincipal(9050L, "13900009050", "STAFF", "FINANCE"));
    }

    @Test
    @DisplayName("下单 → 员工确认 → 账单 PAID → 住户确认完成")
    void payThenConfirmThenComplete() throws Exception {
        String body = mockMvc.perform(post("/api/bills/" + billId + "/payments")
                        .param("channel", "WECHAT")
                        .header("Authorization", resident)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.createdAt").exists())
                .andReturn().getResponse().getContentAsString();

        long paymentId = Long.parseLong(body.replaceAll(".*\"id\":(\\d+).*", "$1"));

        // 员工确认收款：PENDING -> SUCCESS，账单同步
        mockMvc.perform(post("/api/admin/payments/" + paymentId + "/confirm").header("Authorization", staff))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("SUCCESS"));

        String status = jdbc.queryForObject("SELECT status FROM bill WHERE id = ?", String.class, billId);
        Long paid = jdbc.queryForObject("SELECT paid_fen FROM bill WHERE id = ?", Long.class, billId);
        org.assertj.core.api.Assertions.assertThat(status).isEqualTo("PAID");
        org.assertj.core.api.Assertions.assertThat(paid).isEqualTo(10000L);

        // 住户确认完成：SUCCESS -> COMPLETED
        mockMvc.perform(post("/api/payments/" + paymentId + "/complete").header("Authorization", resident))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("COMPLETED"));
    }

    @Test
    @DisplayName("PENDING 状态直接完成 → 409 / 2001（顺序不可颠倒）")
    void completeBeforeConfirmIsRejected() throws Exception {
        String body = mockMvc.perform(post("/api/bills/" + billId + "/payments")
                        .param("channel", "BANK")
                        .header("Authorization", resident))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        long paymentId = Long.parseLong(body.replaceAll(".*\"id\":(\\d+).*", "$1"));

        mockMvc.perform(post("/api/payments/" + paymentId + "/complete").header("Authorization", resident))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(2001));
    }
}
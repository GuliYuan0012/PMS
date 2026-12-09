package com.pms.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/** 我的账单：本人可见、他人不可见、未登录被拒。 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@TestPropertySource(properties = "app.upload-dir=target/test-uploads")
class BillApiTest {

    private static final long OWNER = 601L;
    private static final long OTHER = 602L;

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenProvider tokenProvider;
    @Autowired private JdbcTemplate jdbc;

    private long billId;
    private String ownerToken;
    private String otherToken;

    @BeforeEach
    void setUp() {
        jdbc.update("INSERT IGNORE INTO permissions (code, module, action, description) VALUES "
                + "('order:submit','order','submit','提交报修'),"
                + "('bill:read','bill','read','查看账单'),"
                + "('bill:read_all','bill','read_all','查看全部账单')");
        jdbc.update("INSERT IGNORE INTO role_permissions (role, permission_code) VALUES "
                + "('RESIDENT','order:submit'),('RESIDENT','bill:read'),('STAFF','bill:read_all')");
        jdbc.update("INSERT IGNORE INTO house (id, building_no, unit_no, room_no, area, status) "
                + "VALUES (601,'6','1','601',100.00,'NORMAL')");
        jdbc.update("INSERT IGNORE INTO house (id, building_no, unit_no, room_no, area, status) "
                + "VALUES (602,'6','1','602',100.00,'NORMAL')");
        jdbc.update("INSERT IGNORE INTO resident (house_id, user_id, role, status, start_date) "
                + "VALUES (601, 601, 'OWNER', 'ACTIVE', '2025-01-01')");
        jdbc.update("INSERT IGNORE INTO resident (house_id, user_id, role, status, start_date) "
                + "VALUES (602, 602, 'OWNER', 'ACTIVE', '2025-01-01')");
        jdbc.update("""
                INSERT INTO bill (house_id, fee_item_id, `period`, amount_fen, paid_fen, snapshot_area,
                                  snapshot_price_fen, due_date, status)
                VALUES (601, 1, '2026-12', 12000, 0, 100.00, 120, '2026-12-31', 'PENDING')
                """);
        billId = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);

        ownerToken = "Bearer " + tokenProvider.createToken(new UserPrincipal(OWNER, "6000001", "RESIDENT", null));
        otherToken = "Bearer " + tokenProvider.createToken(new UserPrincipal(OTHER, "6000002", "RESIDENT", null));
    }

    @Test
    @DisplayName("我的账单：返回本人房屋的账单")
    void myBills() throws Exception {
        mockMvc.perform(get("/api/bills/my").header("Authorization", ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data[0].id").value(billId))
                .andExpect(jsonPath("$.data[0].status").value("PENDING"));
    }

    @Test
    @DisplayName("我的账单：别人的账单查不到（列表为空）")
    void myBillsOthersEmpty() throws Exception {
        mockMvc.perform(get("/api/bills/my").header("Authorization", otherToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(0));
    }

    @Test
    @DisplayName("账单详情：他人房屋返回 403 / 1003")
    void detailForbidden() throws Exception {
        mockMvc.perform(get("/api/bills/" + billId).header("Authorization", otherToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));
    }

    @Test
    @DisplayName("账单详情：本人可见")
    void detailOk() throws Exception {
        mockMvc.perform(get("/api/bills/" + billId).header("Authorization", ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.amountFen").value(12000));
    }

    @Test
    @DisplayName("未登录访问账单返回 401")
    void unauthorized() throws Exception {
        mockMvc.perform(get("/api/bills/my"))
                .andExpect(status().isUnauthorized());
    }
}
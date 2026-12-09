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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/** 我的报修：撤销工单。 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@TestPropertySource(properties = "app.upload-dir=target/test-uploads")
class RepairCancelTest {

    private static final long OWNER = 701L;
    private static final long OTHER = 702L;

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenProvider tokenProvider;
    @Autowired private JdbcTemplate jdbc;

    private long orderId;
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
                + "VALUES (701,'7','1','701',100.00,'NORMAL')");
        jdbc.update("INSERT IGNORE INTO resident (house_id, user_id, role, status, start_date) "
                + "VALUES (701, 701, 'OWNER', 'ACTIVE', '2025-01-01')");
        jdbc.update("""
                INSERT INTO repair_order (house_id, creator_id, category, description, urgency, source, status)
                VALUES (701, 701, 'WATER', '要撤销的工单', 'NORMAL', 'RESIDENT', 'PENDING')
                """);
        orderId = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);

        ownerToken = "Bearer " + tokenProvider.createToken(new UserPrincipal(OWNER, "7000001", "RESIDENT", null));
        otherToken = "Bearer " + tokenProvider.createToken(new UserPrincipal(OTHER, "7000002", "RESIDENT", null));
    }

    @Test
    @DisplayName("本人撤销待受理工单：状态变为 CANCELED")
    void cancelOk() throws Exception {
        mockMvc.perform(post("/api/repair-orders/" + orderId + "/cancel").header("Authorization", ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.status").value("CANCELED"));
    }

    @Test
    @DisplayName("他人撤销返回 403 / 1003")
    void cancelForbidden() throws Exception {
        mockMvc.perform(post("/api/repair-orders/" + orderId + "/cancel").header("Authorization", otherToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));
    }
}
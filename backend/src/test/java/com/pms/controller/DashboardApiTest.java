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

/** 看板聚合接口：收费率、欠费、工单、评价。 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@TestPropertySource(properties = "app.upload-dir=target/test-uploads")
class DashboardApiTest {

    private static final long PROJECT = 9401L;

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenProvider tokenProvider;
    @Autowired private JdbcTemplate jdbc;

    private String adminToken;
    private String residentToken;

    @BeforeEach
    void setUp() {
        jdbc.update("INSERT IGNORE INTO permissions (code, module, action, description) VALUES "
                + "('dashboard:read','dashboard','read','查看看板')");
        jdbc.update("INSERT IGNORE INTO role_permissions (role, permission_code) VALUES ('ADMIN','dashboard:read')");

        jdbc.update("INSERT IGNORE INTO project (id, name, address, area, building_count, status) "
                + "VALUES (9401,'看板测试小区','看板路',1000,1,'ENABLED')");
        jdbc.update("INSERT IGNORE INTO house (id, project_id, building_no, unit_no, room_no, area, status) "
                + "VALUES (9401, 9401, 'D1', '1', '101', 90, 'OCCUPIED'), "
                + "       (9402, 9401, 'D1', '1', '102', 90, 'OCCUPIED')");

        // 2027-03：应收 10000，已收 6000（一张成功支付）
        jdbc.update("""
                INSERT INTO bill (id, house_id, fee_item_id, `period`, amount_fen, paid_fen, snapshot_area,
                                  snapshot_price_fen, due_date, status)
                VALUES (9401, 9401, 1, '2027-03', 10000, 6000, 90, 100, '2027-03-31', 'PARTIAL'),
                       (9402, 9402, 1, '2027-03', 5000, 0, 90, 100, '2027-03-31', 'PENDING')
                """);
        jdbc.update("INSERT INTO payment (bill_id, payer_id, channel, trade_no, amount_fen, status) "
                + "VALUES (9401, 9401, 'BANK', 'T9401', 6000, 'SUCCESS')");

        // 工单：2027-03-10 创建，2027-03-10 完成（2 小时）
        jdbc.update("""
                INSERT INTO repair_order (id, house_id, creator_id, category, description, urgency, source,
                                          status, assignee_id, completed_at, created_at)
                VALUES (9401, 9401, 9401, 'WATER', '看板工单', 'NORMAL', 'RESIDENT', 'COMPLETED', 9400,
                        '2027-03-10 12:00:00', '2027-03-10 10:00:00')
                """);
        jdbc.update("""
                INSERT INTO repair_review (id, order_id, reviewer_id, worker_id, rating, content, created_at)
                VALUES (9401, 9401, 9401, 9400, 4, '不错', '2027-03-10 13:00:00')
                """);

        adminToken = "Bearer " + tokenProvider.createToken(new UserPrincipal(9400L, "13900009400", "ADMIN", null));
        residentToken = "Bearer " + tokenProvider.createToken(new UserPrincipal(9401L, "13900009401", "RESIDENT", null));
    }

    @Test
    @DisplayName("聚合数据：收费率、欠费、完成率、均分")
    void overviewNumbers() throws Exception {
        mockMvc.perform(get("/api/admin/dashboard/overview")
                        .param("projectId", String.valueOf(PROJECT))
                        .param("startDate", "2027-01-01")
                        .param("endDate", "2027-12-31")
                        .header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                // 应收 15000，实收 6000 → 收费率 40.0%
                .andExpect(jsonPath("$.data.collection.receivableFen[0]").value(15000))
                .andExpect(jsonPath("$.data.collection.paidFen[0]").value(6000))
                .andExpect(jsonPath("$.data.collection.rate[0]").value(40.0))
                // 欠费只统计待缴/逾期：PENDING 的 5000，1 户（PARTIAL 不计入）
                .andExpect(jsonPath("$.data.arrears.totalFen").value(5000))
                .andExpect(jsonPath("$.data.arrears.houses").value(1))
                // 工单完成率 100%，平均处理 2 小时
                .andExpect(jsonPath("$.data.orders.overall.total").value(1))
                .andExpect(jsonPath("$.data.orders.overall.completionRate").value(100.0))
                .andExpect(jsonPath("$.data.orders.overall.avgHandleHours").value(2.0))
                // 评价均分 4.0
                .andExpect(jsonPath("$.data.rating.avg").value(4.0))
                .andExpect(jsonPath("$.data.rating.count").value(1))
                .andExpect(jsonPath("$.data.summary.orderCompletionRate").value(100.0))
                .andExpect(jsonPath("$.data.summary.avgRating").value(4.0));
    }

    @Test
    @DisplayName("返回 ECharts 友好结构：月份数组与 series 对齐")
    void echartsShape() throws Exception {
        mockMvc.perform(get("/api/admin/dashboard/overview")
                        .param("projectId", String.valueOf(PROJECT))
                        .param("startDate", "2027-01-01")
                        .param("endDate", "2027-12-31")
                        .header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.collection.months[0]").value("2027-03"))
                .andExpect(jsonPath("$.data.orders.months[0]").value("2027-03"))
                .andExpect(jsonPath("$.data.rating.distribution").isArray())
                .andExpect(jsonPath("$.data.arrears.byStatus").isArray())
                .andExpect(jsonPath("$.data.arrears.byProject").isArray());
    }

    @Test
    @DisplayName("日期格式错误 → 400 / 40001")
    void invalidDate() throws Exception {
        mockMvc.perform(get("/api/admin/dashboard/overview")
                        .param("startDate", "2027/01/01")
                        .header("Authorization", adminToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
    }

    @Test
    @DisplayName("住户访问看板 → 403 / 1003")
    void residentForbidden() throws Exception {
        mockMvc.perform(get("/api/admin/dashboard/overview").header("Authorization", residentToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));
    }
}

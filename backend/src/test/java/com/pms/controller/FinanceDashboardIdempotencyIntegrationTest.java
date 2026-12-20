package com.pms.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.pms.security.JwtTokenProvider;
import com.pms.security.UserPrincipal;
import java.nio.charset.StandardCharsets;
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
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

/** 公共聚合层接入后的报表/看板集成：正常、边界、越权、幂等（独立 fixture 131xx）。 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@TestPropertySource(properties = "app.upload-dir=target/test-uploads")
class FinanceDashboardIdempotencyIntegrationTest {

    private static final long PROJECT_A = 13101L;
    private static final long PROJECT_B = 13102L;
    private static final long OWNER = 13111L;
    private static final long STAFF = 13105L;
    private static final long ADMIN = 13106L;

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenProvider tokenProvider;
    @Autowired private JdbcTemplate jdbc;

    private String ownerToken;
    private String staffToken;
    private String adminToken;

    @BeforeEach
    void setUp() {
        jdbc.update("INSERT IGNORE INTO permissions (code, module, action, description) VALUES "
                + "('finance:read','finance','read','查看财务报表'),('finance:export','finance','export','导出财务报表'),"
                + "('dashboard:read','dashboard','read','查看经营看板')");
        jdbc.update("INSERT IGNORE INTO role_permissions (role, permission_code) VALUES "
                + "('STAFF','finance:read'),('STAFF','finance:export'),('STAFF','dashboard:read'),"
                + "('ADMIN','finance:read'),('ADMIN','finance:export'),('ADMIN','dashboard:read')");
        jdbc.update("INSERT IGNORE INTO project (id, name, address, area, building_count, status) VALUES "
                + "(13101,'聚合集成A','A路',1000,1,'ENABLED'), (13102,'聚合集成B','B路',1000,1,'ENABLED')");
        jdbc.update("INSERT IGNORE INTO house (id, project_id, building_no, unit_no, room_no, area, status) VALUES "
                + "(13101,13101,'A1','1','101',90,'OCCUPIED'), (13102,13102,'B1','1','101',90,'OCCUPIED')");
        jdbc.update("INSERT IGNORE INTO fee_item (id, name, charge_type, unit_price_fen, enabled) "
                + "VALUES (13101,'聚合集成费','AREA',100,1)");
        jdbc.update("INSERT IGNORE INTO sys_user (id, phone, password, real_name, user_type, staff_role, status, project_id, created_at) VALUES "
                + "(?, '13900013111', 'x', '聚合集成业主', 'RESIDENT', NULL, 'ACTIVE', NULL, NOW()), "
                + "(?, '13900013105', 'x', '聚合集成员工', 'STAFF', 'MANAGER', 'ACTIVE', ?, NOW()), "
                + "(?, '13900013106', 'x', '聚合集成超管', 'ADMIN', NULL, 'ACTIVE', NULL, NOW())",
                OWNER, STAFF, PROJECT_A, ADMIN);
        jdbc.update("INSERT IGNORE INTO bill (id, house_id, fee_item_id, `period`, amount_fen, paid_fen, snapshot_area, snapshot_price_fen, due_date, status) VALUES "
                + "(13101, 13101, 13101, '2026-01', 10000, 4000, 90, 100, '2026-01-31', 'PENDING'), "
                + "(13102, 13102, 13101, '2026-01', 20000, 20000, 90, 100, '2026-01-31', 'PAID')");
        jdbc.update("INSERT IGNORE INTO payment (id, bill_id, payer_id, channel, trade_no, amount_fen, status, paid_at, remark) VALUES "
                + "(13101, 13101, 13111, 'WECHAT', 'FIN-IDEM-1', 4000, 'SUCCESS', NOW(), '聚合集成'), "
                + "(13102, 13102, 13111, 'CASH', 'FIN-IDEM-2', 20000, 'SUCCESS', NOW(), '聚合集成')");

        ownerToken = bearer(OWNER, "RESIDENT", null);
        staffToken = bearer(STAFF, "STAFF", "MANAGER");
        adminToken = bearer(ADMIN, "ADMIN", null);
    }

    private String bearer(long id, String role, String staffRole) {
        return "Bearer " + tokenProvider.createToken(new UserPrincipal(id, "1390000" + id, role, staffRole));
    }

    @Test
    @DisplayName("财务报表：员工按所属小区隔离；超管全部；重复查询结果幂等")
    void financeReportNormalAndIdempotent() throws Exception {
        // 员工请求 B 小区 → 被收敛到 A 小区，仅统计 A 数据
        MvcResult first = mockMvc.perform(get("/api/admin/finance/report")
                        .param("projectId", String.valueOf(PROJECT_B))
                        .param("startMonth", "2026-01").param("endMonth", "2026-01")
                        .header("Authorization", staffToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.range.projectId").value(PROJECT_A))
                .andExpect(jsonPath("$.data.summary.receivableFen").value(10000))
                .andExpect(jsonPath("$.data.summary.receivedFen").value(4000))
                .andExpect(jsonPath("$.data.summary.arrearsFen").value(6000))
                .andExpect(jsonPath("$.data.monthly[0].month").value("2026-01"))
                .andExpect(jsonPath("$.data.monthly[0].receivableFen").value(10000))
                .andExpect(jsonPath("$.data.monthly[0].receivedFen").value(4000))
                .andExpect(jsonPath("$.data.byProject.length()").value(1))
                .andExpect(jsonPath("$.data.byProject[0].projectId").value(PROJECT_A))
                .andExpect(jsonPath("$.data.byFeeItem[0].receivableFen").value(10000))
                .andExpect(jsonPath("$.data.channelDistribution[?(@.channel == 'CASH')].amountFen")
                        .value(org.hamcrest.Matchers.hasItem(0)))
                .andExpect(jsonPath("$.data.channelDistribution[?(@.channel == 'WECHAT')].amountFen")
                        .value(org.hamcrest.Matchers.hasItem(4000)))
                .andReturn();
        String body1 = first.getResponse().getContentAsString(StandardCharsets.UTF_8);

        // 幂等：同样参数重复查询，返回一致（无写副作用）
        String body2 = mockMvc.perform(get("/api/admin/finance/report")
                        .param("projectId", String.valueOf(PROJECT_B))
                        .param("startMonth", "2026-01").param("endMonth", "2026-01")
                        .header("Authorization", staffToken))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(body1).isEqualTo(body2);

        // 超管不指定小区 → 合并两个小区
        mockMvc.perform(get("/api/admin/finance/report")
                        .param("startMonth", "2026-01").param("endMonth", "2026-01")
                        .header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.range.projectId").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.data.summary.receivableFen").value(30000))
                .andExpect(jsonPath("$.data.summary.receivedFen").value(24000))
                .andExpect(jsonPath("$.data.byProject.length()").value(2))
                .andExpect(jsonPath("$.data.channelDistribution[?(@.channel == 'CASH')].amountFen")
                        .value(org.hamcrest.Matchers.hasItem(20000)));
    }

    @Test
    @DisplayName("财务报表边界与越权：非法月份/开始晚于结束 40001；住户 403/1003；导出写审计")
    void financeBoundaryAndForbidden() throws Exception {
        mockMvc.perform(get("/api/admin/finance/report").param("startMonth", "2026/01")
                        .header("Authorization", staffToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
        mockMvc.perform(get("/api/admin/finance/report").param("startMonth", "2026-02").param("endMonth", "2026-01")
                        .header("Authorization", staffToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
        mockMvc.perform(get("/api/admin/finance/report").header("Authorization", ownerToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));
        mockMvc.perform(get("/api/admin/finance/report/export").header("Authorization", ownerToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));

        // 导出正常 + 每次导出写 EXPORT_FINANCE_REPORT 审计（重复导出重复审计）
        String exportUrl = "/api/admin/finance/report/export?startMonth=2026-01&endMonth=2026-01";
        mockMvc.perform(get(exportUrl).header("Authorization", staffToken)).andExpect(status().isOk());
        mockMvc.perform(get(exportUrl).header("Authorization", staffToken)).andExpect(status().isOk());
        Integer audits = jdbc.queryForObject(
                "SELECT COUNT(*) FROM audit_logs WHERE action = 'EXPORT_FINANCE_REPORT' AND actor_id = ?",
                Integer.class, STAFF);
        assertThat(audits).isEqualTo(2);
    }

    @Test
    @DisplayName("经营看板：正常/幂等/小区收敛；非法日期 40001；项目不存在 40401；住户 403/1003")
    void dashboardBoundaryAndScope() throws Exception {
        // 员工请求 B → 看板 range 收敛到 A
        MvcResult first = mockMvc.perform(get("/api/admin/dashboard/overview")
                        .param("projectId", String.valueOf(PROJECT_B))
                        .param("startDate", "2026-01-01").param("endDate", "2026-01-31")
                        .header("Authorization", staffToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.range.projectId").value(PROJECT_A))
                .andExpect(jsonPath("$.data.collection.months[0]").value("2026-01"))
                .andExpect(jsonPath("$.data.collection.receivableFen[0]").value(10000))
                .andExpect(jsonPath("$.data.collection.paidFen[0]").value(4000))
                .andExpect(jsonPath("$.data.summary.arrearsTotalFen").value(6000))
                .andReturn();
        String body1 = first.getResponse().getContentAsString(StandardCharsets.UTF_8);
        String body2 = mockMvc.perform(get("/api/admin/dashboard/overview")
                        .param("projectId", String.valueOf(PROJECT_B))
                        .param("startDate", "2026-01-01").param("endDate", "2026-01-31")
                        .header("Authorization", staffToken))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(body1).isEqualTo(body2);

        mockMvc.perform(get("/api/admin/dashboard/overview")
                        .param("projectId", String.valueOf(PROJECT_B))
                        .param("startDate", "2026-01-01").param("endDate", "2026-01-31")
                        .header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.range.projectId").value(PROJECT_B))
                .andExpect(jsonPath("$.data.collection.receivableFen[0]").value(20000))
                .andExpect(jsonPath("$.data.collection.paidFen[0]").value(20000));

        mockMvc.perform(get("/api/admin/dashboard/overview").param("startDate", "2026-13-01")
                        .header("Authorization", staffToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
        mockMvc.perform(get("/api/admin/dashboard/overview")
                        .param("startDate", "2026-02-01").param("endDate", "2026-01-01")
                        .header("Authorization", staffToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
        mockMvc.perform(get("/api/admin/dashboard/overview").param("projectId", "999999")
                        .header("Authorization", adminToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40401));
        mockMvc.perform(get("/api/admin/dashboard/overview").header("Authorization", ownerToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));
    }
}

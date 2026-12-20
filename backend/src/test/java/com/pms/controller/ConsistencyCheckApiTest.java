package com.pms.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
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

/** 只读数据一致性校验：8 项检查、权限、问题检出。 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@TestPropertySource(properties = "app.upload-dir=target/test-uploads")
class ConsistencyCheckApiTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenProvider tokenProvider;
    @Autowired private JdbcTemplate jdbc;

    private String admin;
    private String resident;

    @BeforeEach
    void setUp() {
        jdbc.update("INSERT IGNORE INTO permissions (code, module, action, description) VALUES "
                + "('system:audit','system','audit','查看审计日志/数据一致性')");
        jdbc.update("INSERT IGNORE INTO role_permissions (role, permission_code) VALUES ('ADMIN','system:audit')");
        admin = "Bearer " + tokenProvider.createToken(new UserPrincipal(9800L, "13900009800", "ADMIN", null));
        resident = "Bearer " + tokenProvider.createToken(new UserPrincipal(9801L, "13900009801", "RESIDENT", null));
    }

    @Test
    @DisplayName("一致性校验：返回 8 项检查及汇总")
    void structure() throws Exception {
        mockMvc.perform(get("/api/admin/consistency-check").header("Authorization", admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.totalChecks").value(8))
                .andExpect(jsonPath("$.data.checks.length()").value(8))
                .andExpect(jsonPath("$.data.checks[?(@.key == 'bill_payment')]").isNotEmpty())
                .andExpect(jsonPath("$.data.checks[?(@.key == 'order_log')]").isNotEmpty())
                .andExpect(jsonPath("$.data.checks[?(@.key == 'review_score')]").isNotEmpty())
                .andExpect(jsonPath("$.data.checks[?(@.key == 'house_resident_contract')]").isNotEmpty())
                .andExpect(jsonPath("$.data.checks[?(@.key == 'parking_vehicle')]").isNotEmpty())
                .andExpect(jsonPath("$.data.checks[?(@.key == 'account_balance_flow')]").isNotEmpty())
                .andExpect(jsonPath("$.data.checks[?(@.key == 'inspection_repair_order')]").isNotEmpty())
                .andExpect(jsonPath("$.data.checks[?(@.key == 'soft_deleted_project_buildings')]").isNotEmpty())
                .andExpect(header().exists("X-Request-Id"));
    }

    @Test
    @DisplayName("一致性校验：仅 system:audit；匿名 401、住户 403")
    void permission() throws Exception {
        mockMvc.perform(get("/api/admin/consistency-check"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(1002));
        mockMvc.perform(get("/api/admin/consistency-check").header("Authorization", resident))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));
    }

    @Test
    @DisplayName("一致性校验：每类不一致都能检出")
    void detectsInjectedIssues() throws Exception {
        // 基础夹具：软删小区 + 楼栋；项目 9852 用于车位跨小区
        jdbc.update("INSERT INTO project (id, name, address, area, building_count, status, deleted) "
                + "VALUES (9851, '一致性软删小区', '测试路', 1000, 1, 'ENABLED', 1), "
                + "       (9852, '一致性正常小区', '测试路', 1000, 0, 'ENABLED', 0)");
        jdbc.update("INSERT INTO building (id, project_id, name, floor_count, unit_count) "
                + "VALUES (9851, 9851, '一致性楼栋', 6, 1)");
        jdbc.update("INSERT INTO house (id, project_id, building_no, unit_no, room_no, area, status) VALUES "
                + "(9851, 9851, 'D1', '1', '101', 90, 'OCCUPIED'), "
                + "(9852, 9851, 'D1', '1', '102', 90, 'VACANT'), "
                + "(9853, 9851, 'D1', '1', '103', 90, 'OCCUPIED'), "
                + "(9854, 9852, 'D2', '1', '101', 90, 'VACANT')");

        // 1) bill vs payment：已缴 5000 但无成功支付流水
        jdbc.update("INSERT INTO bill (id, house_id, fee_item_id, `period`, amount_fen, paid_fen, "
                + "snapshot_area, snapshot_price_fen, due_date, status) "
                + "VALUES (9851, 9851, 1, '2027-05', 10000, 5000, 90, 100, '2027-05-31', 'PARTIAL')");

        // 2) 工单状态 vs 日志：状态 ACCEPTED 但最后日志 ASSIGNED；另一单无任何日志
        jdbc.update("INSERT INTO repair_order (id, house_id, creator_id, category, description, urgency, source, status, assignee_id) "
                + "VALUES (9851, 9851, 9853, 'WATER', '一致性-日志不匹配', 'NORMAL', 'RESIDENT', 'ACCEPTED', 9853), "
                + "       (9852, 9851, 9853, 'WATER', '一致性-缺日志', 'NORMAL', 'RESIDENT', 'ACCEPTED', 9853), "
                + "       (9853, 9851, 9853, 'WATER', '一致性-评价', 'NORMAL', 'RESIDENT', 'COMPLETED', 9853)");
        jdbc.update("INSERT INTO repair_order_log (id, order_id, action, from_status, to_status, operator_id) "
                + "VALUES (9851, 9851, 'ASSIGN', 'PENDING', 'ASSIGNED', 9853)");

        // 3) 评分 vs 评价：seller_scores 与实时重算不一致 + 评价维修工与工单责任人不一致
        jdbc.update("INSERT INTO seller_scores (user_id, score, level, detail_json, frozen) "
                + "VALUES (9853, 1.0, '新手', '{}', 0)");
        jdbc.update("INSERT INTO repair_review (id, order_id, reviewer_id, worker_id, rating, content) "
                + "VALUES (9851, 9853, 9853, 9854, 5, '一致性评价')");

        // 4) 房屋 vs 住户 vs 合同：VACANT 但有有效住户；合同承租人属于另一房屋
        jdbc.update("INSERT INTO resident (id, house_id, user_id, role, status, start_date) VALUES "
                + "(9855, 9852, 9855, 'OWNER', 'ACTIVE', '2025-01-01'), "
                + "(9857, 9853, 9857, 'OWNER', 'ACTIVE', '2025-01-01')");
        jdbc.update("INSERT INTO lease_contract (id, project_id, house_id, lessor_name, lessee_resident_id, "
                + "start_date, end_date, rent_fen, deposit_fen, pay_cycle, status) "
                + "VALUES (9851, 9851, 9852, '业主', 9857, '2026-01-01', '2026-12-31', 100000, 100000, 'MONTHLY', 'ACTIVE')");

        // 5) 车位 vs 车辆：车辆与车位跨小区
        jdbc.update("INSERT INTO parking_space (id, code, project_id, space_type, house_id, status) "
                + "VALUES (9851, 'CONSIST-9851', 9852, 'RENT', 9854, 'FREE')");
        jdbc.update("INSERT INTO vehicle (id, plate_no, vehicle_type, project_id, space_id, house_id, owner_name, status) "
                + "VALUES (9851, '京Z98511', 'OWNER', 9851, 9851, 9851, '一致性车主', 'ACTIVE')");

        // 6) 余额 vs 流水：有余额但无流水
        jdbc.update("INSERT INTO account_balance (id, project_id, house_id, balance_fen) "
                + "VALUES (9851, 9851, 9851, 1234)");

        // 7) 巡检异常 vs 工单：异常记录未关联工单
        jdbc.update("INSERT INTO inspection_record (id, plan_id, inspector_id, inspected_at, result, abnormal_desc) "
                + "VALUES (9851, 1, 9853, NOW(), 'ABNORMAL', '一致性异常巡检')");

        mockMvc.perform(get("/api/admin/consistency-check").header("Authorization", admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.issues[?(@.checkKey == 'bill_payment' && @.bizId == 9851 && @.type == 'PAID_AMOUNT_MISMATCH')]").isNotEmpty())
                .andExpect(jsonPath("$.data.issues[?(@.checkKey == 'order_log' && @.bizId == 9851 && @.type == 'STATUS_MISMATCH')]").isNotEmpty())
                .andExpect(jsonPath("$.data.issues[?(@.checkKey == 'order_log' && @.bizId == 9852 && @.type == 'MISSING_LOG')]").isNotEmpty())
                .andExpect(jsonPath("$.data.issues[?(@.checkKey == 'review_score' && @.bizId == 9853 && @.type == 'SCORE_STALE')]").isNotEmpty())
                .andExpect(jsonPath("$.data.issues[?(@.checkKey == 'review_score' && @.bizId == 9851 && @.type == 'REVIEW_WORKER_MISMATCH')]").isNotEmpty())
                .andExpect(jsonPath("$.data.issues[?(@.checkKey == 'house_resident_contract' && @.bizId == 9852 && @.type == 'HOUSE_RESIDENT_STATUS')]").isNotEmpty())
                .andExpect(jsonPath("$.data.issues[?(@.checkKey == 'house_resident_contract' && @.bizId == 9851 && @.type == 'LEASE_CONTRACT_MISMATCH')]").isNotEmpty())
                .andExpect(jsonPath("$.data.issues[?(@.checkKey == 'parking_vehicle' && @.bizId == 9851 && @.type == 'VEHICLE_SPACE_MISMATCH')]").isNotEmpty())
                .andExpect(jsonPath("$.data.issues[?(@.checkKey == 'account_balance_flow' && @.bizId == 9851 && @.type == 'ACCOUNT_BALANCE_MISMATCH')]").isNotEmpty())
                .andExpect(jsonPath("$.data.issues[?(@.checkKey == 'inspection_repair_order' && @.bizId == 9851 && @.type == 'ABNORMAL_NO_ORDER')]").isNotEmpty())
                .andExpect(jsonPath("$.data.issues[?(@.checkKey == 'soft_deleted_project_buildings' && @.bizId == 9851 && @.type == 'DELETED_PROJECT_WITH_BUILDINGS')]").isNotEmpty());
    }
}

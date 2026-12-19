package com.pms.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.pms.common.BizException;
import com.pms.security.JwtTokenProvider;
import com.pms.security.UserPrincipal;
import com.pms.service.FlowEngine;
import java.nio.charset.StandardCharsets;
import java.util.Map;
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
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

/** 统一状态流转引擎：配置矩阵、非法流转 2001、角色校验、原因校验、统一日志 + repair_order_log 兼容、配置驱动重载。 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@TestPropertySource(properties = "app.upload-dir=target/test-uploads")
class FlowEngineApiTest {

    private static final long PROJECT = 12001L;
    private static final long HOUSE = 12001L;
    private static final long OWNER = 12011L;
    private static final long STAFF = 12005L;
    private static final long ADMIN = 12006L;

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenProvider tokenProvider;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private FlowEngine flowEngine;

    private String ownerToken;
    private String staffToken;
    private String adminToken;

    @BeforeEach
    void setUp() {
        jdbc.update("INSERT IGNORE INTO permissions (code, module, action, description) VALUES "
                + "('order:submit','order','submit','提交工单'),('order:read','order','read','查看工单'),"
                + "('order:pool','order','pool','工单池'),('order:assign','order','assign','派单'),"
                + "('order:invalidate','order','invalidate','驳回工单'),"
                + "('config:read','config','read','查看配置'),('config:manage','config','manage','修改配置')");
        jdbc.update("INSERT IGNORE INTO role_permissions (role, permission_code) VALUES "
                + "('RESIDENT','order:submit'),('RESIDENT','order:read'),"
                + "('STAFF','order:pool'),('STAFF','order:assign'),('STAFF','order:invalidate'),"
                + "('ADMIN','config:read'),('ADMIN','config:manage')");
        jdbc.update("INSERT IGNORE INTO project (id, name, address, area, building_count, status) VALUES "
                + "(12001,'流转测试小区','流转路',1000,1,'ENABLED')");
        jdbc.update("INSERT IGNORE INTO house (id, project_id, building_no, unit_no, room_no, area, status) "
                + "VALUES (12001, 12001, '流栋', '1', '101', 90, 'OCCUPIED')");
        jdbc.update("INSERT IGNORE INTO sys_user (id, phone, password, real_name, user_type, staff_role, status, created_at) VALUES "
                + "(?, '13900012011', 'x', '流转测试业主', 'RESIDENT', NULL, 'ACTIVE', NOW()), "
                + "(?, '13900012005', 'x', '流转测试员工', 'STAFF', 'MANAGER', 'ACTIVE', NOW()), "
                + "(?, '13900012006', 'x', '流转测试超管', 'ADMIN', NULL, 'ACTIVE', NOW())", OWNER, STAFF, ADMIN);
        jdbc.update("INSERT IGNORE INTO resident (id, house_id, user_id, role, status, start_date) "
                + "VALUES (12051, 12001, 12011, 'OWNER', 'ACTIVE', '2025-01-01')");

        ownerToken = bearer(OWNER, "RESIDENT", null);
        staffToken = bearer(STAFF, "STAFF", "MANAGER");
        adminToken = bearer(ADMIN, "ADMIN", null);
    }

    private String bearer(long id, String role, String staffRole) {
        return "Bearer " + tokenProvider.createToken(new UserPrincipal(id, "1390000" + id, role, staffRole));
    }

    @Test
    @DisplayName("配置矩阵：合法流转、非法流转统一 2001、角色不允许 2001、必须原因 1001")
    void engineConfigAndValidation() throws Exception {
        assertThat(flowEngine.next("REPAIR_ORDER", "PENDING", "ASSIGN")).isEqualTo("ASSIGNED");
        assertThat(flowEngine.next("VISITOR", "APPROVED", "ENTER")).isEqualTo("ENTERED");
        assertThat(flowEngine.requiresReason("REPAIR_ORDER", "INVALIDATE")).isTrue();
        assertThat(flowEngine.isTerminal("REPAIR_ORDER", "CLOSED")).isTrue();
        assertThat(flowEngine.isTerminal("REPAIR_ORDER", "PENDING")).isFalse();

        // 非法流转统一 2001
        assertThatThrownBy(() -> flowEngine.next("VISITOR", "REJECTED", "ENTER"))
                .isInstanceOf(BizException.class)
                .satisfies(e -> assertThat(((BizException) e).getCode()).isEqualTo(2001));

        // 操作角色：VISITOR REGISTERED/APPROVE 仅 STAFF/ADMIN
        assertThatThrownBy(() -> flowEngine.transitionAs("VISITOR", 9999L, "REGISTERED", "APPROVE",
                "RESIDENT", OWNER, "住户越权"))
                .isInstanceOf(BizException.class)
                .satisfies(e -> {
                    assertThat(((BizException) e).getCode()).isEqualTo(2001);
                    assertThat(e.getMessage()).contains("无权");
                });

        // 必须填写原因：REPAIR_ORDER PENDING/INVALIDATE requires_reason=1
        assertThatThrownBy(() -> flowEngine.transitionAs("REPAIR_ORDER", 9999L, "PENDING", "INVALIDATE",
                "STAFF", STAFF, null))
                .isInstanceOf(BizException.class)
                .satisfies(e -> assertThat(((BizException) e).getCode()).isEqualTo(1001));
        assertThat(flowEngine.transitionAs("REPAIR_ORDER", 9999L, "PENDING", "INVALIDATE",
                "STAFF", STAFF, "缺少材料")).isEqualTo("CLOSED");
        // 日志：flow_log + 兼容旧表 repair_order_log
        Integer flowLogs = jdbc.queryForObject(
                "select count(*) from flow_log where module_code = 'REPAIR_ORDER' and biz_id = 9999 and action = 'INVALIDATE'",
                Integer.class);
        assertThat(flowLogs).isEqualTo(1);
        Integer legacyLogs = jdbc.queryForObject(
                "select count(*) from repair_order_log where order_id = 9999 and action = 'INVALIDATE'",
                Integer.class);
        assertThat(legacyLogs).isEqualTo(1);
        Map<String, Object> log = jdbc.queryForMap(
                "select from_state, to_state, operator_role, remark from flow_log "
                        + "where module_code = 'REPAIR_ORDER' and biz_id = 9999 and action = 'INVALIDATE'");
        assertThat(log.get("from_state")).isEqualTo("PENDING");
        assertThat(log.get("to_state")).isEqualTo("CLOSED");
        assertThat(log.get("operator_role")).isEqualTo("STAFF");
        assertThat(log.get("remark")).isEqualTo("缺少材料");
    }

    @Test
    @DisplayName("模块接入：创建/派单走引擎写统一日志 + 旧表；非法流转（派单后撤销）统一 409/2001")
    void apiTransitionsWriteLogs() throws Exception {
        MvcResult created = mockMvc.perform(post("/api/repair-orders").header("Authorization", ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"houseId\":12001,\"category\":\"WATER\",\"description\":\"流转引擎测试\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("PENDING"))
                .andReturn();
        long id = Long.parseLong(created.getResponse().getContentAsString(StandardCharsets.UTF_8)
                .split("\"id\":")[1].split(",")[0]);

        mockMvc.perform(post("/api/admin/repair-orders/" + id + "/approve").header("Authorization", staffToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("ASSIGNED"));

        // 派单后住户撤销：引擎无 ASSIGNED/CANCEL 流转 → 统一 409/2001
        mockMvc.perform(post("/api/repair-orders/" + id + "/cancel").header("Authorization", ownerToken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(2001));

        Integer flowLogs = jdbc.queryForObject(
                "select count(*) from flow_log where module_code = 'REPAIR_ORDER' and biz_id = ?", Integer.class, id);
        assertThat(flowLogs).isEqualTo(2);
        Map<String, Object> assignLog = jdbc.queryForMap(
                "select from_state, to_state, action, operator_role from flow_log "
                        + "where module_code = 'REPAIR_ORDER' and biz_id = ? and action = 'ASSIGN'", id);
        assertThat(assignLog.get("from_state")).isEqualTo("PENDING");
        assertThat(assignLog.get("to_state")).isEqualTo("ASSIGNED");
        assertThat(assignLog.get("operator_role")).isEqualTo("STAFF");

        Integer legacyLogs = jdbc.queryForObject(
                "select count(*) from repair_order_log where order_id = ?", Integer.class, id);
        assertThat(legacyLogs).isEqualTo(2);
        Integer cancelLogs = jdbc.queryForObject(
                "select count(*) from flow_log where module_code = 'REPAIR_ORDER' and biz_id = ? and action = 'CANCEL'",
                Integer.class, id);
        assertThat(cancelLogs).isZero();
    }

    @Test
    @DisplayName("矩阵接口：ADMIN 可查看 6 个模块配置、支持按模块过滤；住户 403")
    void matrixEndpoint() throws Exception {
        mockMvc.perform(get("/api/admin/flows/matrix").header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(6))
                .andExpect(jsonPath("$.data[?(@.module == 'REPAIR_ORDER')].states[0].stateCode")
                        .value(org.hamcrest.Matchers.hasItem("PENDING")))
                .andExpect(jsonPath("$.data[?(@.module == 'REPAIR_ORDER')].states.length()")
                        .value(org.hamcrest.Matchers.hasItem(11)));

        mockMvc.perform(get("/api/admin/flows/matrix").param("module", "VISITOR")
                        .header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].module").value("VISITOR"))
                .andExpect(jsonPath("$.data[0].transitions[?(@.action == 'APPROVE')].to")
                        .value(org.hamcrest.Matchers.hasItem("APPROVED")));

        mockMvc.perform(get("/api/admin/flows/matrix").header("Authorization", ownerToken))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("配置驱动：新增配置行 reload 后立即生效，删除后失效")
    void configDrivenReload() throws Exception {
        jdbc.update("insert into flow_state (module_code, state_code, state_name, terminal, sort) "
                + "values ('TEST_FLOW','A','A',0,1),('TEST_FLOW','B','B',1,2)");
        jdbc.update("insert into flow_transition (module_code, from_state, action, to_state, allowed_roles, requires_reason) "
                + "values ('TEST_FLOW','A','GO','B','ADMIN',0)");
        flowEngine.reload();
        assertThat(flowEngine.next("TEST_FLOW", "A", "GO")).isEqualTo("B");
        assertThatThrownBy(() -> flowEngine.transitionAs("TEST_FLOW", 1L, "A", "GO", "STAFF", STAFF, null))
                .isInstanceOf(BizException.class)
                .satisfies(e -> assertThat(((BizException) e).getCode()).isEqualTo(2001));
        assertThat(flowEngine.transitionAs("TEST_FLOW", 1L, "A", "GO", "ADMIN", ADMIN, "ok")).isEqualTo("B");

        jdbc.update("delete from flow_transition where module_code = 'TEST_FLOW'");
        jdbc.update("delete from flow_state where module_code = 'TEST_FLOW'");
        flowEngine.reload();
        assertThatThrownBy(() -> flowEngine.next("TEST_FLOW", "A", "GO"))
                .isInstanceOf(BizException.class)
                .satisfies(e -> assertThat(((BizException) e).getCode()).isEqualTo(2001));
    }
}

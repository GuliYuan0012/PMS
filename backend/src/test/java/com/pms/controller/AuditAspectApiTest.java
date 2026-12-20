package com.pms.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.pms.security.JwtTokenProvider;
import com.pms.security.UserPrincipal;
import com.pms.service.ConfigService;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.AfterEach;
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

/** @Audit AOP：操作人、脱敏参数、结果、耗时；失败也记录；状态流转进审计。 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@TestPropertySource(properties = "app.upload-dir=target/test-uploads")
class AuditAspectApiTest {

    private static final long PROJECT = 12201L;
    private static final long HOUSE = 12201L;
    private static final long OWNER = 12211L;
    private static final long STAFF = 12205L;
    private static final long ADMIN = 12206L;

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenProvider tokenProvider;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ConfigService configService;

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
                + "(12201,'审计测试小区','审计路',1000,1,'ENABLED')");
        jdbc.update("INSERT IGNORE INTO house (id, project_id, building_no, unit_no, room_no, area, status) "
                + "VALUES (12201, 12201, '审栋', '1', '101', 90, 'OCCUPIED')");
        jdbc.update("INSERT IGNORE INTO sys_user (id, phone, password, real_name, user_type, staff_role, status, created_at) VALUES "
                + "(?, '13900012211', 'x', '审计测试业主', 'RESIDENT', NULL, 'ACTIVE', NOW()), "
                + "(?, '13900012205', 'x', '审计测试员工', 'STAFF', 'MANAGER', 'ACTIVE', NOW()), "
                + "(?, '13900012206', 'x', '审计测试超管', 'ADMIN', NULL, 'ACTIVE', NOW())", OWNER, STAFF, ADMIN);
        jdbc.update("INSERT IGNORE INTO resident (id, house_id, user_id, role, status, start_date) "
                + "VALUES (12251, 12201, 12211, 'OWNER', 'ACTIVE', '2025-01-01')");
        ownerToken = bearer(OWNER, "RESIDENT", null);
        staffToken = bearer(STAFF, "STAFF", "MANAGER");
        adminToken = bearer(ADMIN, "ADMIN", null);
    }

    @AfterEach
    void restoreConfig() {
        configService.reloadAll();
    }

    private String bearer(long id, String role, String staffRole) {
        return "Bearer " + tokenProvider.createToken(new UserPrincipal(id, "1390000" + id, role, staffRole));
    }

    @Test
    @DisplayName("成功写操作：自动记录操作人/脱敏参数/结果/耗时；配置值等敏感参数打码")
    void configCreateAuditMasked() throws Exception {
        mockMvc.perform(post("/api/admin/configs").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"configKey\":\"audit.mask.test\",\"configValue\":\"topsecret-aspect-value\","
                                + "\"description\":\"审计测试\",\"encrypted\":false}"))
                .andExpect(status().isOk());

        String detail = jdbc.queryForObject(
                "select detail_json from audit_logs where action = 'CONFIG_CREATE' and target = ? order by id desc limit 1",
                String.class, "sys_config:audit.mask.test");
        assertThat(detail).contains("params: key=audit.mask.test").contains("configValue=***")
                .contains("success: true").contains("durationMs:")
                .doesNotContain("topsecret-aspect-value").doesNotContain("topsecret");
        Long actor = jdbc.queryForObject(
                "select actor_id from audit_logs where action = 'CONFIG_CREATE' and target = ? order by id desc limit 1",
                Long.class, "sys_config:audit.mask.test");
        assertThat(actor).isEqualTo(ADMIN);
    }

    @Test
    @DisplayName("失败写操作：也写审计，包含操作人/参数/失败结果/耗时/异常类型")
    void failedOperationAudited() throws Exception {
        mockMvc.perform(put("/api/admin/configs/not.exist.audit.key").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"configValue\":\"x\"}"))
                .andExpect(status().isNotFound());

        String detail = jdbc.queryForObject(
                "select detail_json from audit_logs where action = 'CONFIG_UPDATE' and target = ? order by id desc limit 1",
                String.class, "sys_config:not.exist.audit.key");
        assertThat(detail).contains("success: false").contains("error: BizException").contains("durationMs:")
                .contains("key=not.exist.audit.key");
        Long actor = jdbc.queryForObject(
                "select actor_id from audit_logs where action = 'CONFIG_UPDATE' and target = ? order by id desc limit 1",
                Long.class, "sys_config:not.exist.audit.key");
        assertThat(actor).isEqualTo(ADMIN);
    }

    @Test
    @DisplayName("状态流转进审计：每次流转都写 STATE_TRANSITION（成功与非法流转均记录）")
    void flowTransitionAudited() throws Exception {
        MvcResult created = mockMvc.perform(post("/api/repair-orders").header("Authorization", ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"houseId\":12201,\"category\":\"WATER\",\"description\":\"审计流转测试\"}"))
                .andExpect(status().isOk())
                .andReturn();
        long id = Long.parseLong(created.getResponse().getContentAsString(StandardCharsets.UTF_8)
                .split("\"id\":")[1].split(",")[0]);

        mockMvc.perform(post("/api/admin/repair-orders/" + id + "/approve").header("Authorization", staffToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("ASSIGNED"));

        // 派单后住户撤销 → 非法流转（2001），同样记录失败审计
        mockMvc.perform(post("/api/repair-orders/" + id + "/cancel").header("Authorization", ownerToken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(2001));

        String assignAudit = jdbc.queryForObject(
                "select detail_json from audit_logs where action = 'STATE_TRANSITION' and target = ? "
                        + "and detail_json like '%action=ASSIGN%' order by id desc limit 1",
                String.class, "flow:" + id);
        assertThat(assignAudit).contains("module=REPAIR_ORDER").contains("from=PENDING")
                .contains("action=ASSIGN").contains("success: true").contains("ASSIGNED");
        Integer failedTransitions = jdbc.queryForObject(
                "select count(*) from audit_logs where action = 'STATE_TRANSITION' and target = ? "
                        + "and detail_json like '%success: false%'", Integer.class, "flow:" + id);
        assertThat(failedTransitions).isEqualTo(1);

        // 业务动作本身的审计也自动生成（操作人/结果/耗时）
        String orderAudit = jdbc.queryForObject(
                "select detail_json from audit_logs where action = 'ORDER_APPROVE' and target = ? order by id desc limit 1",
                String.class, "repair_order:" + id);
        assertThat(orderAudit).contains("params:").contains("success: true").contains("durationMs:");
        Long actor = jdbc.queryForObject(
                "select actor_id from audit_logs where action = 'ORDER_APPROVE' and target = ? order by id desc limit 1",
                Long.class, "repair_order:" + id);
        assertThat(actor).isEqualTo(STAFF);
    }
}

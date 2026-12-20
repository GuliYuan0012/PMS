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
import com.pms.service.NotificationService;
import com.pms.service.NotificationType;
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
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

/** 跨模块集成（状态流转 + 通知 + 配置）：正常、边界、越权、幂等（独立 fixture 133xx）。 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@TestPropertySource(properties = "app.upload-dir=target/test-uploads")
class CrossModuleSecurityIdempotencyTest {

    private static final long PROJECT = 13301L;
    private static final long HOUSE = 13301L;
    private static final long OWNER = 13311L;
    private static final long OTHER = 13312L;
    private static final long STAFF = 13305L;
    private static final long ADMIN = 13306L;

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenProvider tokenProvider;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private NotificationService notificationService;
    @Autowired private ConfigService configService;

    private String ownerToken;
    private String otherToken;
    private String staffToken;
    private String adminToken;

    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();
        jdbc.update("INSERT IGNORE INTO permissions (code, module, action, description) VALUES "
                + "('order:submit','order','submit','提交报修'),('order:read','order','read','查看报修'),"
                + "('order:pool','order','pool','工单池'),('order:assign','order','assign','派单'),"
                + "('order:invalidate','order','invalidate','驳回'),('notification:read','notification','read','站内消息'),"
                + "('config:read','config','read','查看配置'),('config:manage','config','manage','修改配置')");
        jdbc.update("INSERT IGNORE INTO role_permissions (role, permission_code) VALUES "
                + "('RESIDENT','order:submit'),('RESIDENT','order:read'),('RESIDENT','notification:read'),"
                + "('STAFF','order:pool'),('STAFF','order:assign'),('STAFF','order:invalidate'),('STAFF','notification:read'),"
                + "('ADMIN','config:read'),('ADMIN','config:manage'),('ADMIN','notification:read')");
        jdbc.update("INSERT IGNORE INTO project (id, name, address, area, building_count, status) VALUES "
                + "(13301,'跨模块小区','跨模块路',1000,1,'ENABLED')");
        jdbc.update("INSERT IGNORE INTO house (id, project_id, building_no, unit_no, room_no, area, status) "
                + "VALUES (13301,13301,'跨1','1','101',90,'OCCUPIED')");
        jdbc.update("INSERT IGNORE INTO sys_user (id, phone, password, real_name, user_type, staff_role, status, created_at) VALUES "
                + "(?, '13900013311', 'x', '跨模块业主', 'RESIDENT', NULL, 'ACTIVE', NOW()), "
                + "(?, '13900013312', 'x', '跨模块他人', 'RESIDENT', NULL, 'ACTIVE', NOW()), "
                + "(?, '13900013305', 'x', '跨模块员工', 'STAFF', 'MANAGER', 'ACTIVE', NOW()), "
                + "(?, '13900013306', 'x', '跨模块超管', 'ADMIN', NULL, 'ACTIVE', NOW())",
                OWNER, OTHER, STAFF, ADMIN);
        jdbc.update("INSERT IGNORE INTO resident (id, house_id, user_id, role, status, start_date) "
                + "VALUES (13351, 13301, 13311, 'OWNER', 'ACTIVE', '2025-01-01')");

        ownerToken = bearer(OWNER, "RESIDENT", null);
        otherToken = bearer(OTHER, "RESIDENT", null);
        staffToken = bearer(STAFF, "STAFF", "MANAGER");
        adminToken = bearer(ADMIN, "ADMIN", null);
    }

    @AfterEach
    void restore() {
        SecurityContextHolder.clearContext();
        jdbc.update("UPDATE sys_config SET config_value = '10' WHERE config_key = 'security.login.lock-minutes'");
        configService.reloadAll();
    }

    private String bearer(long id, String role, String staffRole) {
        return "Bearer " + tokenProvider.createToken(new UserPrincipal(id, "1390000" + id, role, staffRole));
    }

    @Test
    @DisplayName("状态流转幂等拒绝：派单后撤销连续两次均 409/2001，订单状态保持 ASSIGNED")
    void flowIdempotentRejection() throws Exception {
        MvcResult created = mockMvc.perform(post("/api/repair-orders").header("Authorization", ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"houseId\":13301,\"category\":\"WATER\",\"description\":\"跨模块流转测试\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.status").value("PENDING"))
                .andReturn();
        long id = Long.parseLong(created.getResponse().getContentAsString(StandardCharsets.UTF_8)
                .split("\"id\":")[1].split(",")[0]);

        mockMvc.perform(post("/api/admin/repair-orders/" + id + "/approve").header("Authorization", staffToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.status").value("ASSIGNED"));

        // 派单后住户撤销属于非法流转：两次都 409/2001（幂等拒绝，不改变状态）
        for (int i = 0; i < 2; i++) {
            mockMvc.perform(post("/api/repair-orders/" + id + "/cancel").header("Authorization", ownerToken))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value(2001));
        }
        assertThat(jdbc.queryForObject("select status from repair_order where id = ?", String.class, id))
                .isEqualTo("ASSIGNED");
        Integer failedTransitionAudits = jdbc.queryForObject(
                "select count(*) from audit_logs where action = 'STATE_TRANSITION' and target = ? "
                        + "and detail_json like '%success: false%'", Integer.class, "flow:" + id);
        assertThat(failedTransitionAudits).isEqualTo(2);
    }

    @Test
    @DisplayName("通知越权与幂等：他人标记已读 40401；本人重复已读 200 且未读数保持 0；非法类型 40001")
    void notificationIsolationAndIdempotent() throws Exception {
        notificationService.send(OWNER, NotificationType.SYSTEM, "跨模块通知", "内容", 13301L);
        long notificationId = jdbc.queryForObject(
                "select max(id) from notification where user_id = ?", Long.class, OWNER);

        // 越权：他人标记已读 → 404 / 40401
        mockMvc.perform(post("/api/notifications/" + notificationId + "/read")
                        .header("Authorization", otherToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40401));
        assertThat(jdbc.queryForObject("select cast(is_read as signed) from notification where id = ?",
                Integer.class, notificationId)).isZero();

        // 正常读取 + 幂等重复读取
        mockMvc.perform(post("/api/notifications/" + notificationId + "/read")
                        .header("Authorization", ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.read").value(true))
                .andExpect(jsonPath("$.data.unreadCount").value(0));
        mockMvc.perform(post("/api/notifications/" + notificationId + "/read")
                        .header("Authorization", ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.unreadCount").value(0));

        // 边界：通知类型枚举校验
        mockMvc.perform(get("/api/notifications").param("type", "BAD_TYPE")
                        .header("Authorization", ownerToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
    }

    @Test
    @DisplayName("配置分组边界：分组超过 50 字符 40001 且不生效；合法更新即时生效")
    void configGroupBoundary() throws Exception {
        String tooLong = "组".repeat(51);
        mockMvc.perform(put("/api/admin/configs/security.login.lock-minutes").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"configValue\":\"11\",\"configGroup\":\"" + tooLong + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
        assertThat(configService.getInt("security.login.lock-minutes", 10)).isEqualTo(10);
        assertThat(jdbc.queryForObject(
                "select config_group from sys_config where config_key = 'security.login.lock-minutes'", String.class))
                .isEqualTo("登录与安全");

        mockMvc.perform(put("/api/admin/configs/security.login.lock-minutes").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"configValue\":\"11\",\"configGroup\":\"登录与安全\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.configValue").value("11"))
                .andExpect(jsonPath("$.data.configGroup").value("登录与安全"));
        assertThat(configService.getInt("security.login.lock-minutes", 10)).isEqualTo(11);
    }
}

package com.pms.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.pms.security.JwtTokenProvider;
import com.pms.security.UserPrincipal;
import java.time.LocalDate;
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

/** 设备管理：CRUD、筛选、保修提醒、删除校验巡检单、状态变更审计、数据范围。 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@TestPropertySource(properties = "app.upload-dir=target/test-uploads")
class DeviceApiTest {

    private static final long PROJECT = 9701L;
    private static final long OTHER_PROJECT = 9702L;
    private static final long STAFF = 9705L;
    private static final long ADMIN = 9706L;

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenProvider tokenProvider;
    @Autowired private JdbcTemplate jdbc;

    private String adminToken;
    private String staffToken;
    private String residentToken;

    @BeforeEach
    void setUp() {
        jdbc.update("INSERT IGNORE INTO project (id, name, address, area, building_count, status) VALUES "
                + "(9701,'设备测试小区','设备路',1000,1,'ENABLED'), (9702,'设备测试小区B','设备路',1000,1,'ENABLED')");
        jdbc.update("INSERT IGNORE INTO building (id, project_id, name, floor_count, unit_count) "
                + "VALUES (9701, 9701, '设备A栋', 1, 1), (9702, 9702, '设备B栋', 1, 1)");
        jdbc.update("INSERT IGNORE INTO sys_user (id, phone, password, real_name, user_type, staff_role, status, project_id, created_at) "
                + "VALUES (?, '13900009705', 'x', '设备测试员工', 'STAFF', 'MANAGER', 'ACTIVE', ?, NOW())", STAFF, PROJECT);
        jdbc.update("INSERT IGNORE INTO sys_user (id, phone, password, real_name, user_type, status, created_at) "
                + "VALUES (?, '13900009706', 'x', '设备测试超管', 'ADMIN', 'ACTIVE', NOW())", ADMIN);

        adminToken = bearer(ADMIN, "ADMIN", null);
        staffToken = bearer(STAFF, "STAFF", "MANAGER");
        residentToken = bearer(9707, "RESIDENT", null);
    }

    private String bearer(long id, String role, String staffRole) {
        return "Bearer " + tokenProvider.createToken(new UserPrincipal(id, "1390000" + id, role, staffRole));
    }

    private String deviceJson(String name, String type, long projectId, String status, LocalDate warranty) {
        return "{\"name\":\"" + name + "\",\"deviceType\":\"" + type + "\",\"projectId\":" + projectId
                + ",\"buildingId\":" + (projectId == PROJECT ? 9701 : 9702) + ",\"location\":\"1层大厅\",\"brandModel\":\"三菱 GPS-III\","
                + "\"installDate\":\"" + LocalDate.now().minusYears(1) + "\","
                + "\"warrantyUntil\":\"" + warranty + "\","
                + "\"ownerName\":\"张工\",\"status\":\"" + status + "\"}";
    }

    private long createDevice(String token, String name, String type, long projectId, LocalDate warranty) throws Exception {
        String body = mockMvc.perform(post("/api/admin/devices").header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(deviceJson(name, type, projectId, "NORMAL", warranty)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return Long.parseLong(body.replaceAll(".*\"id\":(\\d+).*", "$1"));
    }

    @Test
    @DisplayName("新增设备并可查询详情；非法类型 → 40001")
    void createAndDetail() throws Exception {
        long id = createDevice(adminToken, "1号电梯", "ELEVATOR", PROJECT, LocalDate.now().plusDays(200));

        mockMvc.perform(get("/api/admin/devices/" + id).header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("1号电梯"))
                .andExpect(jsonPath("$.data.device_type").value("ELEVATOR"))
                .andExpect(jsonPath("$.data.project_name").value("设备测试小区"))
                .andExpect(jsonPath("$.data.building_name").value("设备A栋"));

        mockMvc.perform(post("/api/admin/devices").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(deviceJson("坏类型", "BAD_TYPE", PROJECT, "NORMAL", LocalDate.now().plusDays(10))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
    }

    @Test
    @DisplayName("按类型/小区/状态筛选")
    void filterByTypeProjectStatus() throws Exception {
        createDevice(adminToken, "电梯A", "ELEVATOR", PROJECT, LocalDate.now().plusDays(200));
        createDevice(adminToken, "消防A", "FIRE", PROJECT, LocalDate.now().plusDays(200));
        createDevice(adminToken, "电梯B", "ELEVATOR", OTHER_PROJECT, LocalDate.now().plusDays(200));

        mockMvc.perform(get("/api/admin/devices")
                        .param("projectId", String.valueOf(PROJECT))
                        .param("deviceType", "ELEVATOR")
                        .header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.list[0].name").value("电梯A"));

        mockMvc.perform(get("/api/admin/devices").param("deviceType", "FIRE").header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1));

        mockMvc.perform(get("/api/admin/devices").param("status", "NORMAL").header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(3));
    }

    @Test
    @DisplayName("保修到期提醒：30 天内到期的返回，更远的返回不到")
    void warrantyExpiring() throws Exception {
        createDevice(adminToken, "快到期的水泵", "PUMP", PROJECT, LocalDate.now().plusDays(10));
        createDevice(adminToken, "很久以后的水泵", "PUMP", PROJECT, LocalDate.now().plusDays(200));

        mockMvc.perform(get("/api/admin/devices/warranty-expiring")
                        .param("projectId", String.valueOf(PROJECT))
                        .header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].name").value("快到期的水泵"));

        mockMvc.perform(get("/api/admin/devices")
                        .param("projectId", String.valueOf(PROJECT))
                        .param("warrantyExpiring", "true")
                        .header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1));
    }

    @Test
    @DisplayName("删除前校验未完成巡检单：有 PENDING 巡检 → 42201，完成后可删除")
    void deleteBlockedByPendingInspection() throws Exception {
        long id = createDevice(adminToken, "2号电梯", "ELEVATOR", PROJECT, LocalDate.now().plusDays(100));
        jdbc.update("INSERT INTO inspection_order (device_id, status) VALUES (?, 'PENDING')", id);

        mockMvc.perform(delete("/api/admin/devices/" + id).header("Authorization", adminToken))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(42201));

        jdbc.update("UPDATE inspection_order SET status = 'COMPLETED' WHERE device_id = ?", id);
        mockMvc.perform(delete("/api/admin/devices/" + id).header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.deleted").value(true));

        mockMvc.perform(get("/api/admin/devices/" + id).header("Authorization", adminToken))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("状态变更写审计；报废后不可恢复（409/2001）")
    void statusChangeAuditedAndScrappedTerminal() throws Exception {
        long id = createDevice(adminToken, "3号水泵", "PUMP", PROJECT, LocalDate.now().plusDays(100));

        mockMvc.perform(patch("/api/admin/devices/" + id + "/status").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"REPAIRING\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("REPAIRING"));

        String detail = jdbc.queryForObject(
                "select detail_json from audit_logs where action = 'DEVICE_STATUS_CHANGE' and target = ? order by id desc limit 1",
                String.class, "device:" + id);
        assertThat(detail).contains("params: id=" + id).contains("status=REPAIRING").contains("success: true");

        mockMvc.perform(patch("/api/admin/devices/" + id + "/status").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"SCRAPPED\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(patch("/api/admin/devices/" + id + "/status").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"NORMAL\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(2001));

        // 编辑时改状态也会写审计
        mockMvc.perform(put("/api/admin/devices/" + id).header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(deviceJson("3号水泵", "PUMP", PROJECT, "NORMAL", LocalDate.now().plusDays(100))))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("员工只能看/操作本小区设备；住户无权访问")
    void scopeAndPermission() throws Exception {
        createDevice(adminToken, "本小区设备", "ACCESS", PROJECT, LocalDate.now().plusDays(100));
        createDevice(adminToken, "别小区设备", "ACCESS", OTHER_PROJECT, LocalDate.now().plusDays(100));

        mockMvc.perform(get("/api/admin/devices").header("Authorization", staffToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.list[0].name").value("本小区设备"));

        mockMvc.perform(get("/api/admin/devices").header("Authorization", residentToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));
    }
}

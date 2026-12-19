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
import org.springframework.transaction.annotation.Transactional;

/** 巡检：计划 CRUD、任务生成防重、记录提交、异常自动生成工单、数据范围。 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@TestPropertySource(properties = "app.upload-dir=target/test-uploads")
class InspectionApiTest {

    private static final long PROJECT = 9801L;
    private static final long OTHER = 9802L;
    private static final long STAFF = 9805L;
    private static final long ADMIN = 9806L;

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenProvider tokenProvider;
    @Autowired private JdbcTemplate jdbc;

    private String adminToken;
    private String staffToken;
    private String residentToken;

    @BeforeEach
    void setUp() {
        jdbc.update("INSERT IGNORE INTO permissions (code, module, action, description) VALUES "
                + "('inspection:read','inspection','read','查看巡检'),('inspection:manage','inspection','manage','维护巡检')");
        jdbc.update("INSERT IGNORE INTO role_permissions (role, permission_code) VALUES "
                + "('STAFF','inspection:read'),('STAFF','inspection:manage'),('ADMIN','inspection:read'),('ADMIN','inspection:manage')");
        jdbc.update("INSERT IGNORE INTO project (id, name, address, area, building_count, status) VALUES "
                + "(9801,'巡检测试小区','巡检路',1000,1,'ENABLED'), (9802,'巡检测试小区B','巡检路',1000,1,'ENABLED')");
        jdbc.update("INSERT IGNORE INTO house (id, project_id, building_no, unit_no, room_no, area, status) "
                + "VALUES (9801, 9801, '巡检栋', '1', '101', 90, 'OCCUPIED')");
        jdbc.update("INSERT IGNORE INTO device (id, name, device_type, project_id, status) "
                + "VALUES (9801, '巡检电梯', 'ELEVATOR', 9801, 'NORMAL')");
        jdbc.update("INSERT IGNORE INTO sys_user (id, phone, password, real_name, user_type, staff_role, status, project_id, created_at) "
                + "VALUES (?, '13900009805', 'x', '巡检测试员工', 'STAFF', 'MANAGER', 'ACTIVE', ?, NOW())", STAFF, PROJECT);
        jdbc.update("INSERT IGNORE INTO sys_user (id, phone, password, real_name, user_type, status, created_at) "
                + "VALUES (?, '13900009806', 'x', '巡检测试超管', 'ADMIN', 'ACTIVE', NOW())", ADMIN);

        adminToken = bearer(ADMIN, "ADMIN", null);
        staffToken = bearer(STAFF, "STAFF", "MANAGER");
        residentToken = bearer(9807, "RESIDENT", null);
    }

    private String bearer(long id, String role, String staffRole) {
        return "Bearer " + tokenProvider.createToken(new UserPrincipal(id, "1390000" + id, role, staffRole));
    }

    private String planJson(String name, long projectId, boolean devicePlan, String type, String area) {
        String target = devicePlan ? "\"deviceId\":9801," : "\"area\":\"" + area + "\",";
        return "{\"name\":\"" + name + "\",\"projectId\":" + projectId + "," + target
                + "\"inspectionType\":\"" + type + "\",\"ownerName\":\"李主管\"}";
    }

    private long createPlan(String name, String type, boolean devicePlan) throws Exception {
        mockMvc.perform(post("/api/admin/inspection/plans").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(planJson(name, PROJECT, devicePlan, type, "公共走廊")))
                .andExpect(status().isOk());
        return jdbc.queryForObject("select max(id) from inspection_plan where name = ?", Long.class, name);
    }

    @Test
    @DisplayName("计划 CRUD + 状态切换；缺设备与区域 → 40001")
    void planCrud() throws Exception {
        long id = createPlan("电梯日检", "DAILY", true);

        mockMvc.perform(get("/api/admin/inspection/plans/" + id).header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("电梯日检"))
                .andExpect(jsonPath("$.data.inspection_type").value("DAILY"))
                .andExpect(jsonPath("$.data.status").value("ACTIVE"))
                .andExpect(jsonPath("$.data.device_name").value("巡检电梯"));

        mockMvc.perform(put("/api/admin/inspection/plans/" + id).header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(planJson("电梯月检", PROJECT, true, "MONTHLY", null)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("电梯月检"))
                .andExpect(jsonPath("$.data.inspection_type").value("MONTHLY"));

        mockMvc.perform(patch("/api/admin/inspection/plans/" + id + "/status").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"PAUSED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("PAUSED"));

        mockMvc.perform(post("/api/admin/inspection/plans").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"无目标\",\"projectId\":9801,\"inspectionType\":\"DAILY\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(1001));

        mockMvc.perform(post("/api/admin/inspection/plans").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"区域周检\",\"projectId\":9801,\"area\":\"公共走廊\",\"inspectionType\":\"WEEKLY\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.area").value("公共走廊"));

        mockMvc.perform(delete("/api/admin/inspection/plans/" + id).header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.deleted").value(true));

        mockMvc.perform(get("/api/admin/inspection/plans/" + id).header("Authorization", adminToken))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("同一计划同一周期只生成一张任务（重复触发生成 0 条）")
    void generateTaskOncePerPeriod() throws Exception {
        long id = createPlan("门禁日检", "DAILY", false);

        mockMvc.perform(post("/api/admin/inspection/plans/" + id + "/generate").header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.created").value(1));

        mockMvc.perform(post("/api/admin/inspection/plans/" + id + "/generate").header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.created").value(0));

        Integer tasks = jdbc.queryForObject(
                "select count(*) from inspection_order where plan_id = ?", Integer.class, id);
        assertThat(tasks).isEqualTo(1);

        mockMvc.perform(get("/api/admin/inspection/tasks").header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.list[0].status").value("PENDING"))
                .andExpect(jsonPath("$.data.list[0].plan_name").value("门禁日检"));
    }

    @Test
    @DisplayName("提交正常记录：任务置 COMPLETED，记录可查询")
    void submitNormalRecord() throws Exception {
        long id = createPlan("消防日检", "DAILY", false);
        mockMvc.perform(post("/api/admin/inspection/plans/" + id + "/generate").header("Authorization", adminToken))
                .andExpect(status().isOk());
        long taskId = jdbc.queryForObject("select max(id) from inspection_order where plan_id = ?", Long.class, id);

        mockMvc.perform(post("/api/admin/inspection/records").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"planId\":" + id + ",\"taskId\":" + taskId
                                + ",\"result\":\"NORMAL\",\"images\":[\"/uploads/inspection/a.jpg\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.result").value("NORMAL"))
                .andExpect(jsonPath("$.data.task_id").value(taskId))
                .andExpect(jsonPath("$.data.image_urls").value("/uploads/inspection/a.jpg"));

        String taskStatus = jdbc.queryForObject(
                "select status from inspection_order where id = ?", String.class, taskId);
        assertThat(taskStatus).isEqualTo("COMPLETED");

        mockMvc.perform(get("/api/admin/inspection/records").header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1));

        // 已完成的记录不能再次提交
        mockMvc.perform(post("/api/admin/inspection/records").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"planId\":" + id + ",\"taskId\":" + taskId + ",\"result\":\"NORMAL\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(2001));
    }

    @Test
    @DisplayName("异常记录自动生成维修工单（走工单状态机入口，source=STAFF/PENDING）")
    void abnormalCreatesRepairOrder() throws Exception {
        long id = createPlan("电梯周检", "WEEKLY", true);
        mockMvc.perform(post("/api/admin/inspection/plans/" + id + "/generate").header("Authorization", adminToken))
                .andExpect(status().isOk());
        long task = jdbc.queryForObject("select max(id) from inspection_order where plan_id = ?", Long.class, id);

        String body = mockMvc.perform(post("/api/admin/inspection/records").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"planId\":" + id + ",\"taskId\":" + task + ",\"result\":\"ABNORMAL\","
                                + "\"abnormalDesc\":\"电梯异响\",\"images\":[\"/uploads/inspection/a.png\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.result").value("ABNORMAL"))
                .andExpect(jsonPath("$.data.repair_order_id").isNumber())
                .andReturn().getResponse().getContentAsString();

        Map<String, Object> record = jdbc.queryForMap(
                "select repair_order_id from inspection_record where plan_id = ? order by id desc limit 1", id);
        long orderId = ((Number) record.get("repair_order_id")).longValue();
        Map<String, Object> order = jdbc.queryForMap(
                "select status, source, category, description, creator_id from repair_order where id = ?", orderId);
        assertThat(order.get("status")).isEqualTo("PENDING");
        assertThat(order.get("source")).isEqualTo("STAFF");
        assertThat(order.get("category")).isEqualTo("ELEVATOR");
        assertThat(String.valueOf(order.get("description"))).contains("巡检异常").contains("电梯异响");

        Integer logs = jdbc.queryForObject(
                "select count(*) from repair_order_log where order_id = ? and action = 'SUBMIT'", Integer.class, orderId);
        assertThat(logs).isEqualTo(1);

        Integer audits = jdbc.queryForObject(
                "select count(*) from audit_logs where action = 'INSPECTION_RECORD_SUBMIT' and target like 'inspection_record:%'",
                Integer.class);
        assertThat(audits).isGreaterThanOrEqualTo(1);
        assertThat(body).contains("\"result\":\"ABNORMAL\"");
    }

    @Test
    @DisplayName("异常缺描述 → 40001/1001；非法图片地址 → 40001")
    void validationErrors() throws Exception {
        long id = createPlan("水泵月检", "MONTHLY", false);

        mockMvc.perform(post("/api/admin/inspection/records").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"planId\":" + id + ",\"result\":\"ABNORMAL\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(1001));

        mockMvc.perform(post("/api/admin/inspection/records").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"planId\":" + id + ",\"result\":\"NORMAL\",\"images\":[\"http://evil/x.jpg\"]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
    }

    @Test
    @DisplayName("员工只能看本小区巡检计划；住户无权访问")
    void scopeAndPermission() throws Exception {
        createPlan("本小区计划", "DAILY", false);
        mockMvc.perform(post("/api/admin/inspection/plans").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"别小区计划\",\"projectId\":9802,\"area\":\"B区\",\"inspectionType\":\"DAILY\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/admin/inspection/plans").header("Authorization", staffToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.list[0].name").value("本小区计划"));

        mockMvc.perform(get("/api/admin/inspection/plans").header("Authorization", residentToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));
    }
}

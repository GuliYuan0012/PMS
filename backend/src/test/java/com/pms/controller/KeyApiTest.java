package com.pms.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

/** 钥匙：登记、借出可用数量校验、归还状态回写、逾期提醒、删除限制、数据范围、审计。 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@TestPropertySource(properties = "app.upload-dir=target/test-uploads")
class KeyApiTest {

    private static final long PROJECT = 10401L;
    private static final long OTHER = 10402L;
    private static final long HOUSE = 10401L;
    private static final long STAFF = 10405L;
    private static final long ADMIN = 10406L;

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenProvider tokenProvider;
    @Autowired private JdbcTemplate jdbc;

    private String adminToken;
    private String staffToken;
    private String residentToken;

    @BeforeEach
    void setUp() {
        jdbc.update("INSERT IGNORE INTO permissions (code, module, action, description) VALUES "
                + "('key:read','key','read','查看钥匙'),('key:manage','key','manage','管理钥匙')");
        jdbc.update("INSERT IGNORE INTO role_permissions (role, permission_code) VALUES "
                + "('STAFF','key:read'),('STAFF','key:manage'),('ADMIN','key:read'),('ADMIN','key:manage')");
        jdbc.update("INSERT IGNORE INTO project (id, name, address, area, building_count, status) VALUES "
                + "(10401,'钥匙测试小区','钥匙路',1000,1,'ENABLED'), (10402,'钥匙测试小区B','钥匙路',1000,1,'ENABLED')");
        jdbc.update("INSERT IGNORE INTO house (id, project_id, building_no, unit_no, room_no, area, status) "
                + "VALUES (10401, 10401, '钥栋', '1', '101', 90, 'OCCUPIED'), (10402, 10402, '钥栋B', '1', '101', 90, 'OCCUPIED')");
        jdbc.update("INSERT IGNORE INTO sys_user (id, phone, password, real_name, user_type, staff_role, status, project_id, created_at) "
                + "VALUES (?, '13900010405', 'x', '钥匙测试员工', 'STAFF', 'MANAGER', 'ACTIVE', ?, NOW())", STAFF, PROJECT);
        jdbc.update("INSERT IGNORE INTO sys_user (id, phone, password, real_name, user_type, status, created_at) "
                + "VALUES (?, '13900010406', 'x', '钥匙测试超管', 'ADMIN', 'ACTIVE', NOW())", ADMIN);

        adminToken = bearer(ADMIN, "ADMIN", null);
        staffToken = bearer(STAFF, "STAFF", "MANAGER");
        residentToken = bearer(10407, "RESIDENT", null);
    }

    private String bearer(long id, String role, String staffRole) {
        return "Bearer " + tokenProvider.createToken(new UserPrincipal(id, "1390000" + id, role, staffRole));
    }

    private long register(String type, int qty) throws Exception {
        MvcResult r = mockMvc.perform(post("/api/admin/keys/records").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"houseId\":10401,\"keyType\":\"" + type + "\",\"quantity\":" + qty + ",\"keeper\":\"物业前台\"}"))
                .andExpect(status().isOk())
                .andReturn();
        return Long.parseLong(r.getResponse().getContentAsString().replaceAll(".*\"id\":(\\d+).*", "$1"));
    }

    @Test
    @DisplayName("登记、借出（可用数量校验）、部分归还、全部归还状态回写、审计")
    void registerBorrowReturn() throws Exception {
        long id = register("DOOR", 3);

        mockMvc.perform(get("/api/admin/keys/records").param("houseId", "10401").header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.list[0].available_quantity").value(3))
                .andExpect(jsonPath("$.data.list[0].status").value("IN_STOCK"));

        // 借出 2 把
        mockMvc.perform(post("/api/admin/keys/records/" + id + "/borrow").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"borrower\":\"维修工张师傅\",\"quantity\":2}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.available_quantity").value(1))
                .andExpect(jsonPath("$.data.status").value("LENT"))
                .andExpect(jsonPath("$.data.borrower").value("维修工张师傅"))
                .andExpect(jsonPath("$.data.due_at").isNotEmpty());

        // 超过可用数量 → 42201
        mockMvc.perform(post("/api/admin/keys/records/" + id + "/borrow").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"borrower\":\"维修工张师傅\",\"quantity\":5}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(42201));

        // 借出中禁止删除
        mockMvc.perform(delete("/api/admin/keys/records/" + id).header("Authorization", adminToken))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(42201));

        // 部分归还 1 把 → 还在借出中
        mockMvc.perform(post("/api/admin/keys/records/" + id + "/return").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"quantity\":1}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.available_quantity").value(2))
                .andExpect(jsonPath("$.data.status").value("LENT"));

        // 归还剩余 → 状态回写 IN_STOCK
        mockMvc.perform(post("/api/admin/keys/records/" + id + "/return").header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.available_quantity").value(3))
                .andExpect(jsonPath("$.data.status").value("IN_STOCK"))
                .andExpect(jsonPath("$.data.returned_at").isNotEmpty());

        Integer borrowAudits = jdbc.queryForObject(
                "select count(*) from audit_logs where action = 'KEY_BORROW' and target = ?", Integer.class, "key_record:" + id);
        Integer returnAudits = jdbc.queryForObject(
                "select count(*) from audit_logs where action = 'KEY_RETURN' and target = ?", Integer.class, "key_record:" + id);
        assertThat(borrowAudits).isEqualTo(2); // 成功 1 次 + 失败尝试 1 次（统一审计记录结果）
        assertThat(returnAudits).isEqualTo(2);
        Integer failedBorrow = jdbc.queryForObject(
                "select count(*) from audit_logs where action = 'KEY_BORROW' and target = ? and detail_json like '%success: false%'",
                Integer.class, "key_record:" + id);
        assertThat(failedBorrow).isEqualTo(1);
    }

    @Test
    @DisplayName("无可用钥匙时借出 → 42201")
    void borrowWhenNoneAvailable() throws Exception {
        long id = register("MAILBOX", 1);
        mockMvc.perform(post("/api/admin/keys/records/" + id + "/borrow").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"borrower\":\"甲\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/admin/keys/records/" + id + "/borrow").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"borrower\":\"乙\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(42201));
    }

    @Test
    @DisplayName("逾期未还提醒：应归还时间已过的借出记录进入列表并写提醒审计")
    void overdueReminder() throws Exception {
        long id = register("UNIT", 2);
        mockMvc.perform(post("/api/admin/keys/records/" + id + "/borrow").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"borrower\":\"保洁李阿姨\",\"quantity\":1}"))
                .andExpect(status().isOk());
        jdbc.update("update key_record set due_at = date_sub(now(), interval 1 day) where id = ?", id);

        mockMvc.perform(get("/api/admin/keys/records/overdue").header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].id").value((int) id))
                .andExpect(jsonPath("$.data[0].borrower").value("保洁李阿姨"));

        mockMvc.perform(post("/api/admin/keys/records/overdue-check").header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.overdue").value(org.hamcrest.Matchers.greaterThanOrEqualTo(1)));

        Integer reminds = jdbc.queryForObject(
                "select count(*) from audit_logs where action = 'KEY_OVERDUE_REMIND' and target = ?",
                Integer.class, "key_record:" + id);
        assertThat(reminds).isEqualTo(1);
    }

    @Test
    @DisplayName("非法类型 40001；归还非借出记录 409/2001")
    void validationErrors() throws Exception {
        mockMvc.perform(post("/api/admin/keys/records").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"houseId\":10401,\"keyType\":\"BAD\",\"quantity\":1}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));

        long id = register("DOOR", 1);
        mockMvc.perform(post("/api/admin/keys/records/" + id + "/return").header("Authorization", adminToken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(2001));
    }

    @Test
    @DisplayName("员工只看本小区钥匙；住户无权访问")
    void scopeAndPermission() throws Exception {
        register("DOOR", 1);
        jdbc.update("insert into key_record (project_id, house_id, key_type, quantity, available_quantity, status) "
                + "values (10402, 10402, 'DOOR', 1, 1, 'IN_STOCK')");

        mockMvc.perform(get("/api/admin/keys/records").header("Authorization", staffToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.list[0].house_id").value(HOUSE));

        mockMvc.perform(get("/api/admin/keys/records").header("Authorization", residentToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));
    }
}

package com.pms.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

/** 装修备案：提交/审核（房屋标记）/巡查/验收退押金/违规关联 incident/数据范围。 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@TestPropertySource(properties = "app.upload-dir=target/test-uploads")
class RenovationApiTest {

    private static final long PROJECT = 10501L;
    private static final long HOUSE = 10501L;
    private static final long STAFF = 10505L;
    private static final long ADMIN = 10506L;

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenProvider tokenProvider;
    @Autowired private JdbcTemplate jdbc;

    private String adminToken;
    private String staffToken;
    private String residentToken;

    @BeforeEach
    void setUp() {
        jdbc.update("INSERT IGNORE INTO permissions (code, module, action, description) VALUES "
                + "('renovation:read','renovation','read','查看装修'),('renovation:manage','renovation','manage','管理装修')");
        jdbc.update("INSERT IGNORE INTO role_permissions (role, permission_code) VALUES "
                + "('STAFF','renovation:read'),('STAFF','renovation:manage'),('ADMIN','renovation:read'),('ADMIN','renovation:manage')");
        jdbc.update("INSERT INTO fee_item (name, charge_type, unit_price_fen, enabled) "
                + "SELECT '装修押金', 'FIXED', 0, 1 FROM DUAL WHERE NOT EXISTS (SELECT 1 FROM fee_item WHERE name = '装修押金')");
        jdbc.update("INSERT IGNORE INTO project (id, name, address, area, building_count, status) VALUES "
                + "(10501,'装修测试小区','装修路',1000,1,'ENABLED'), (10502,'装修测试小区B','装修路',1000,1,'ENABLED')");
        jdbc.update("INSERT IGNORE INTO house (id, project_id, building_no, unit_no, room_no, area, status) "
                + "VALUES (10501, 10501, '装栋', '1', '101', 90, 'OCCUPIED'), (10502, 10502, '装栋B', '1', '101', 90, 'OCCUPIED')");
        jdbc.update("INSERT IGNORE INTO sys_user (id, phone, password, real_name, user_type, staff_role, status, project_id, created_at) "
                + "VALUES (?, '13900010505', 'x', '装修测试员工', 'STAFF', 'MANAGER', 'ACTIVE', ?, NOW())", STAFF, PROJECT);
        jdbc.update("INSERT IGNORE INTO sys_user (id, phone, password, real_name, user_type, status, created_at) "
                + "VALUES (?, '13900010506', 'x', '装修测试超管', 'ADMIN', 'ACTIVE', NOW())", ADMIN);

        adminToken = bearer(ADMIN, "ADMIN", null);
        staffToken = bearer(STAFF, "STAFF", "MANAGER");
        residentToken = bearer(10507, "RESIDENT", null);
    }

    private String bearer(long id, String role, String staffRole) {
        return "Bearer " + tokenProvider.createToken(new UserPrincipal(id, "1390000" + id, role, staffRole));
    }

    private long submit(String owner, long depositFen) throws Exception {
        MvcResult r = mockMvc.perform(post("/api/admin/renovations/records").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"houseId\":10501,\"ownerName\":\"" + owner + "\",\"companyName\":\"装饰公司\","
                                + "\"startDate\":\"2027-02-01\",\"endDate\":\"2027-04-30\",\"depositFen\":" + depositFen + "}"))
                .andExpect(status().isOk())
                .andReturn();
        return Long.parseLong(r.getResponse().getContentAsString().replaceAll(".*\"id\":(\\d+).*", "$1"));
    }

    @Test
    @DisplayName("备案提交：押金生成账单并记收款流水；同房屋在办备案不可重复")
    void submitAndDepositBill() throws Exception {
        long id = submit("业主赵", 200000);

        mockMvc.perform(get("/api/admin/renovations/records/" + id).header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("REGISTERED"))
                .andExpect(jsonPath("$.data.deposit_fen").value(200000))
                .andExpect(jsonPath("$.data.deposit_bill_id").isNumber());

        Long billId = jdbc.queryForObject(
                "select deposit_bill_id from renovation_record where id = ?", Long.class, id);
        String billStatus = jdbc.queryForObject("select status from bill where id = ?", String.class, billId);
        String feeName = jdbc.queryForObject(
                "select f.name from bill b join fee_item f on f.id = b.fee_item_id where b.id = ?", String.class, billId);
        assertThat(billStatus).isEqualTo("PAID");
        assertThat(feeName).isEqualTo("装修押金");
        Integer paid = jdbc.queryForObject(
                "select count(*) from payment where bill_id = ? and status = 'SUCCESS'", Integer.class, billId);
        assertThat(paid).isEqualTo(1);

        mockMvc.perform(post("/api/admin/renovations/records").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"houseId\":10501,\"ownerName\":\"重复\",\"startDate\":\"2027-02-01\",\"endDate\":\"2027-03-01\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40902));
    }

    @Test
    @DisplayName("审核通过：施工中 + 房屋标记 RENOVATING；巡查记录可查；驳回为 REJECTED")
    void reviewAndPatrol() throws Exception {
        long id = submit("业主赵", 200000);

        mockMvc.perform(post("/api/admin/renovations/records/" + id + "/review").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"approved\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CONSTRUCTION"));

        String houseStatus = jdbc.queryForObject("select status from house where id = ?", String.class, HOUSE);
        assertThat(houseStatus).isEqualTo("RENOVATING");

        mockMvc.perform(post("/api/admin/renovations/records/" + id + "/patrols").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"现场围挡规范，未见违规施工\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/admin/renovations/records/" + id + "/patrols").header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].content").value("现场围挡规范，未见违规施工"));

        // 验收
        mockMvc.perform(post("/api/admin/renovations/records/" + id + "/accept").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"acceptanceNote\":\"验收合格\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("ACCEPTED"))
                .andExpect(jsonPath("$.data.acceptance_note").value("验收合格"))
                .andExpect(jsonPath("$.data.refund_payment_id").isNumber());
        String restored = jdbc.queryForObject("select status from house where id = ?", String.class, HOUSE);
        assertThat(restored).isEqualTo("OCCUPIED");

        Long billId = jdbc.queryForObject("select deposit_bill_id from renovation_record where id = ?", Long.class, id);
        Integer refunds = jdbc.queryForObject(
                "select count(*) from payment where bill_id = ? and status = 'REFUNDED' and amount_fen = 200000",
                Integer.class, billId);
        assertThat(refunds).isEqualTo(1);

        Integer audits = jdbc.queryForObject(
                "select count(*) from audit_logs where action = 'RENOVATION_DEPOSIT_REFUND' and target = ?",
                Integer.class, "renovation_record:" + id);
        assertThat(audits).isEqualTo(1);

        // 重复验收 409/2001
        mockMvc.perform(post("/api/admin/renovations/records/" + id + "/accept").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"acceptanceNote\":\"再次验收\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(2001));

        // 另起一条记录并驳回（房屋已验收释放，可再备案）
        long id2 = submit("业主钱", 100000);
        mockMvc.perform(post("/api/admin/renovations/records/" + id2 + "/review").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"approved\":false,\"remark\":\"材料不齐\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("REJECTED"));
    }

    @Test
    @DisplayName("违规：状态 VIOLATION 并关联 incident")
    void violationCreatesIncident() throws Exception {
        long id = submit("业主孙", 0);
        mockMvc.perform(post("/api/admin/renovations/records/" + id + "/review").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"approved\":true}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/admin/renovations/records/" + id + "/violation").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"description\":\"违规拆改承重墙\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("VIOLATION"))
                .andExpect(jsonPath("$.data.incident_id").isNumber());

        Long incidentId = jdbc.queryForObject("select incident_id from renovation_record where id = ?", Long.class, id);
        String incidentTitle = jdbc.queryForObject("select title from incident where id = ?", String.class, incidentId);
        assertThat(incidentTitle).contains("装修违规");
        String incidentStatus = jdbc.queryForObject("select status from incident where id = ?", String.class, incidentId);
        assertThat(incidentStatus).isEqualTo("OPEN");
    }

    @Test
    @DisplayName("删除：仅备案中可删；备案中不可巡查/验收（409/2001）")
    void deleteAndStateGuards() throws Exception {
        long id = submit("业主李", 0);
        mockMvc.perform(post("/api/admin/renovations/records/" + id + "/accept").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"acceptanceNote\":\"验收\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(2001));
        mockMvc.perform(delete("/api/admin/renovations/records/" + id).header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.deleted").value(true));
        mockMvc.perform(get("/api/admin/renovations/records/" + id).header("Authorization", adminToken))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("员工只看本小区装修记录；住户无权访问")
    void scopeAndPermission() throws Exception {
        submit("业主周", 0);

        mockMvc.perform(get("/api/admin/renovations/records").header("Authorization", staffToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1));

        mockMvc.perform(get("/api/admin/renovations/records").header("Authorization", residentToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));
    }
}

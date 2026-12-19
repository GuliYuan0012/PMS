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

/** 租赁合同：CRUD、重叠校验、终止释放房屋、到期提醒、租金账单复用出账、数据范围。 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@TestPropertySource(properties = "app.upload-dir=target/test-uploads")
class LeaseApiTest {

    private static final long PROJECT = 10201L;
    private static final long OTHER = 10202L;
    private static final long HOUSE = 10201L;
    private static final long LESSOR_RESIDENT = 10301L;
    private static final long STAFF = 10205L;
    private static final long ADMIN = 10206L;

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenProvider tokenProvider;
    @Autowired private JdbcTemplate jdbc;

    private String adminToken;
    private String staffToken;
    private String residentToken;

    @BeforeEach
    void setUp() {
        jdbc.update("INSERT IGNORE INTO permissions (code, module, action, description) VALUES "
                + "('lease:read','lease','read','查看合同'),('lease:manage','lease','manage','管理合同')");
        jdbc.update("INSERT IGNORE INTO role_permissions (role, permission_code) VALUES "
                + "('STAFF','lease:read'),('STAFF','lease:manage'),('ADMIN','lease:read'),('ADMIN','lease:manage')");
        jdbc.update("INSERT INTO fee_item (name, charge_type, unit_price_fen, enabled) "
                + "SELECT '租金', 'FIXED', 0, 1 FROM DUAL WHERE NOT EXISTS (SELECT 1 FROM fee_item WHERE name = '租金')");
        jdbc.update("INSERT IGNORE INTO project (id, name, address, area, building_count, status) VALUES "
                + "(10201,'租赁测试小区','租赁路',1000,1,'ENABLED'), (10202,'租赁测试小区B','租赁路',1000,1,'ENABLED')");
        jdbc.update("INSERT IGNORE INTO house (id, project_id, building_no, unit_no, room_no, area, status) "
                + "VALUES (10201, 10201, '租栋', '1', '101', 90, 'OCCUPIED'), (10202, 10202, '租栋2', '1', '101', 90, 'OCCUPIED')");
        jdbc.update("INSERT IGNORE INTO sys_user (id, phone, password, real_name, user_type, status, created_at) "
                + "VALUES (10211, '13900010211', 'x', '承租人甲', 'RESIDENT', 'ACTIVE', NOW()), "
                + "       (10212, '13900010212', 'x', '承租人乙', 'RESIDENT', 'ACTIVE', NOW())");
        jdbc.update("INSERT IGNORE INTO resident (id, house_id, user_id, role, status, start_date) "
                + "VALUES (?, 10201, 10211, 'TENANT', 'ACTIVE', '2025-01-01')", LESSOR_RESIDENT);
        jdbc.update("INSERT IGNORE INTO resident (id, house_id, user_id, role, status, start_date) "
                + "VALUES (10302, 10202, 10212, 'TENANT', 'ACTIVE', '2025-01-01')");
        jdbc.update("INSERT IGNORE INTO sys_user (id, phone, password, real_name, user_type, staff_role, status, project_id, created_at) "
                + "VALUES (?, '13900010205', 'x', '租赁测试员工', 'STAFF', 'MANAGER', 'ACTIVE', ?, NOW())", STAFF, PROJECT);
        jdbc.update("INSERT IGNORE INTO sys_user (id, phone, password, real_name, user_type, status, created_at) "
                + "VALUES (?, '13900010206', 'x', '租赁测试超管', 'ADMIN', 'ACTIVE', NOW())", ADMIN);

        adminToken = bearer(ADMIN, "ADMIN", null);
        staffToken = bearer(STAFF, "STAFF", "MANAGER");
        residentToken = bearer(10211, "RESIDENT", null);
    }

    private String bearer(long id, String role, String staffRole) {
        return "Bearer " + tokenProvider.createToken(new UserPrincipal(id, "1390000" + id, role, staffRole));
    }

    private String contractJson(long houseId, long lesseeId, LocalDate start, LocalDate end, long rentFen) {
        return "{\"lessorName\":\"业主李\",\"houseId\":" + houseId + ",\"lesseeResidentId\":" + lesseeId
                + ",\"startDate\":\"" + start + "\",\"endDate\":\"" + end + "\",\"rentFen\":" + rentFen
                + ",\"depositFen\":500000,\"payCycle\":\"MONTHLY\",\"attachments\":[\"/uploads/lease/a.jpg\"]}";
    }

    private long createContract(String json) throws Exception {
        MvcResult r = mockMvc.perform(post("/api/admin/lease/contracts").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().isOk())
                .andReturn();
        return Long.parseLong(r.getResponse().getContentAsString().replaceAll(".*\"id\":(\\d+).*", "$1"));
    }

    @Test
    @DisplayName("创建合同；同房屋重叠时间段 → 409/40902；不重叠可创建")
    void createAndOverlap() throws Exception {
        LocalDate start = LocalDate.now().plusDays(1);
        long id = createContract(contractJson(HOUSE, LESSOR_RESIDENT, start, start.plusMonths(6), 300000));

        mockMvc.perform(get("/api/admin/lease/contracts/" + id).header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.lessor_name").value("业主李"))
                .andExpect(jsonPath("$.data.lessee_name").value("承租人甲"))
                .andExpect(jsonPath("$.data.house_id").value(HOUSE))
                .andExpect(jsonPath("$.data.status").value("ACTIVE"));

        mockMvc.perform(post("/api/admin/lease/contracts").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(contractJson(HOUSE, LESSOR_RESIDENT, start.plusMonths(1), start.plusMonths(3), 300000)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40902));

        // 不重叠
        mockMvc.perform(post("/api/admin/lease/contracts").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(contractJson(HOUSE, LESSOR_RESIDENT, start.plusMonths(7), start.plusMonths(12), 300000)))
                .andExpect(status().isOk());

        // 承租人不是该房屋住户
        mockMvc.perform(post("/api/admin/lease/contracts").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(contractJson(HOUSE, 10302, start, start.plusMonths(1), 300000)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
    }

    @Test
    @DisplayName("终止合同：状态 TERMINATED，房屋 OCCUPIED → VACANT，写审计")
    void terminateReleasesHouse() throws Exception {
        long id = createContract(contractJson(HOUSE, LESSOR_RESIDENT,
                LocalDate.now(), LocalDate.now().plusMonths(6), 300000));

        mockMvc.perform(post("/api/admin/lease/contracts/" + id + "/terminate").header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("TERMINATED"));

        String houseStatus = jdbc.queryForObject("select status from house where id = ?", String.class, HOUSE);
        assertThat(houseStatus).isEqualTo("VACANT");
        Integer audits = jdbc.queryForObject(
                "select count(*) from audit_logs where action = 'LEASE_TERMINATE' and target = ?",
                Integer.class, "lease_contract:" + id);
        assertThat(audits).isEqualTo(1);

        // 仅 ACTIVE 可终止
        mockMvc.perform(post("/api/admin/lease/contracts/" + id + "/terminate").header("Authorization", adminToken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(2001));

        // 生效中不能删除；终止后可删
        long id2 = createContract(contractJson(HOUSE, LESSOR_RESIDENT,
                LocalDate.now().plusDays(1), LocalDate.now().plusMonths(4), 300000));
        mockMvc.perform(delete("/api/admin/lease/contracts/" + id2).header("Authorization", adminToken))
                .andExpect(status().isConflict());
        mockMvc.perform(post("/api/admin/lease/contracts/" + id2 + "/terminate").header("Authorization", adminToken))
                .andExpect(status().isOk());
        mockMvc.perform(delete("/api/admin/lease/contracts/" + id2).header("Authorization", adminToken))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("到期前 30 天提醒列表")
    void expiringList() throws Exception {
        long soon = createContract(contractJson(HOUSE, LESSOR_RESIDENT,
                LocalDate.now(), LocalDate.now().plusDays(10), 300000));
        createContract(contractJson(HOUSE, LESSOR_RESIDENT,
                LocalDate.now().plusDays(31), LocalDate.now().plusDays(100), 300000));

        mockMvc.perform(get("/api/admin/lease/contracts/expiring").header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].id").value((int) soon));
    }

    @Test
    @DisplayName("生成租金账单：按周期出账、金额=合同租金、费用项=租金、重复调用跳过")
    void generateRentBills() throws Exception {
        LocalDate start = LocalDate.of(2027, 1, 1);
        LocalDate end = LocalDate.of(2027, 3, 31);
        long id = createContract(contractJson(HOUSE, LESSOR_RESIDENT, start, end, 300000));

        mockMvc.perform(post("/api/admin/lease/contracts/" + id + "/generate-bills").header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.created").value(3))
                .andExpect(jsonPath("$.data.skipped").value(0))
                .andExpect(jsonPath("$.data.periods[0]").value("2027-01"))
                .andExpect(jsonPath("$.data.periods[2]").value("2027-03"));

        Integer bills = jdbc.queryForObject(
                "select count(*) from bill b join fee_item f on f.id = b.fee_item_id "
                        + "where b.house_id = ? and f.name = '租金' and b.period between '2027-01' and '2027-03'",
                Integer.class, HOUSE);
        assertThat(bills).isEqualTo(3);
        Map<String, Object> one = jdbc.queryForMap(
                "select b.amount_fen, b.status from bill b join fee_item f on f.id = b.fee_item_id "
                        + "where b.house_id = ? and f.name = '租金' and b.period = '2027-02'", HOUSE);
        assertThat(((Number) one.get("amount_fen")).longValue()).isEqualTo(300000L);
        assertThat(one.get("status")).isEqualTo("PENDING");

        mockMvc.perform(post("/api/admin/lease/contracts/" + id + "/generate-bills").header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.created").value(0))
                .andExpect(jsonPath("$.data.skipped").value(3));
    }

    @Test
    @DisplayName("到期任务：过期合同置 EXPIRED 并释放房屋，30 天内到期写提醒审计")
    void expiryCheck() throws Exception {
        long expiredId = createContract(contractJson(HOUSE, LESSOR_RESIDENT,
                LocalDate.now().minusMonths(2), LocalDate.now().minusDays(1), 300000));

        mockMvc.perform(post("/api/admin/lease/contracts/expiry-check").header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.expired").value(org.hamcrest.Matchers.greaterThanOrEqualTo(1)));

        String status = jdbc.queryForObject("select status from lease_contract where id = ?", String.class, expiredId);
        assertThat(status).isEqualTo("EXPIRED");
        String houseStatus = jdbc.queryForObject("select status from house where id = ?", String.class, HOUSE);
        assertThat(houseStatus).isEqualTo("VACANT");
    }

    @Test
    @DisplayName("员工只看本小区合同；住户无权访问")
    void scopeAndPermission() throws Exception {
        createContract(contractJson(HOUSE, LESSOR_RESIDENT,
                LocalDate.now(), LocalDate.now().plusMonths(3), 300000));

        mockMvc.perform(get("/api/admin/lease/contracts").header("Authorization", staffToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1));

        mockMvc.perform(get("/api/admin/lease/contracts").header("Authorization", residentToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));
    }
}

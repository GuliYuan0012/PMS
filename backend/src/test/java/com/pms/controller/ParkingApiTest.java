package com.pms.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.pms.security.JwtTokenProvider;
import com.pms.security.UserPrincipal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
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

/** 停车：车位/车辆 CRUD、月租续费出账、到期降级、计费规则、出入与临停计费、数据范围。 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@TestPropertySource(properties = "app.upload-dir=target/test-uploads")
class ParkingApiTest {

    private static final long PROJECT = 9901L;
    private static final long OTHER = 9902L;
    private static final long STAFF = 9905L;
    private static final long ADMIN = 9906L;
    private static final long HOUSE = 9901L;

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenProvider tokenProvider;
    @Autowired private JdbcTemplate jdbc;

    private String adminToken;
    private String staffToken;
    private String residentToken;

    @BeforeEach
    void setUp() {
        jdbc.update("INSERT IGNORE INTO permissions (code, module, action, description) VALUES "
                + "('parking:read','parking','read','查看停车'),('parking:manage','parking','manage','管理停车')");
        jdbc.update("INSERT IGNORE INTO role_permissions (role, permission_code) VALUES "
                + "('STAFF','parking:read'),('STAFF','parking:manage'),('ADMIN','parking:read'),('ADMIN','parking:manage')");
        jdbc.update("INSERT IGNORE INTO fee_item (id, name, charge_type, unit_price_fen, enabled) "
                + "VALUES (6, '停车费', 'FIXED', 15000, 1)");
        jdbc.update("INSERT IGNORE INTO project (id, name, address, area, building_count, status) VALUES "
                + "(9901,'停车测试小区','停车路',1000,1,'ENABLED'), (9902,'停车测试小区B','停车路',1000,1,'ENABLED')");
        jdbc.update("INSERT IGNORE INTO house (id, project_id, building_no, unit_no, room_no, area, status) "
                + "VALUES (9901, 9901, 'P栋', '1', '101', 90, 'OCCUPIED'), (9902, 9902, 'Q栋', '1', '101', 90, 'OCCUPIED')");
        jdbc.update("INSERT IGNORE INTO sys_user (id, phone, password, real_name, user_type, staff_role, status, project_id, created_at) "
                + "VALUES (?, '13900009905', 'x', '停车测试员工', 'STAFF', 'MANAGER', 'ACTIVE', ?, NOW())", STAFF, PROJECT);
        jdbc.update("INSERT IGNORE INTO sys_user (id, phone, password, real_name, user_type, status, created_at) "
                + "VALUES (?, '13900009906', 'x', '停车测试超管', 'ADMIN', 'ACTIVE', NOW())", ADMIN);

        adminToken = bearer(ADMIN, "ADMIN", null);
        staffToken = bearer(STAFF, "STAFF", "MANAGER");
        residentToken = bearer(9907, "RESIDENT", null);
    }

    private String bearer(long id, String role, String staffRole) {
        return "Bearer " + tokenProvider.createToken(new UserPrincipal(id, "1390000" + id, role, staffRole));
    }

    private long createSpace(String code) throws Exception {
        mockMvc.perform(post("/api/admin/parking/spaces").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"" + code + "\",\"projectId\":9901,\"spaceType\":\"RENT\",\"houseId\":9901}"))
                .andExpect(status().isOk());
        return jdbc.queryForObject("select id from parking_space where project_id = 9901 and code = ?", Long.class, code);
    }

    private long createVehicle(String plate, String type, long houseId, LocalDate validUntil) throws Exception {
        String valid = validUntil == null ? "null" : "\"" + validUntil + "\"";
        mockMvc.perform(post("/api/admin/parking/vehicles").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"plateNo\":\"" + plate + "\",\"vehicleType\":\"" + type + "\",\"projectId\":9901,"
                                + "\"houseId\":" + houseId + ",\"ownerName\":\"车主\",\"validUntil\":" + valid + "}"))
                .andExpect(status().isOk());
        return jdbc.queryForObject("select id from vehicle where plate_no = ?", Long.class, plate);
    }

    @Test
    @DisplayName("车位 CRUD + 筛选；有车辆绑定 → 删除 42201")
    void spaceCrud() throws Exception {
        long spaceId = createSpace("A-001");

        mockMvc.perform(get("/api/admin/parking/spaces").param("projectId", "9901")
                        .param("spaceType", "RENT").param("status", "FREE")
                        .header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.list[0].code").value("A-001"));

        mockMvc.perform(put("/api/admin/parking/spaces/" + spaceId).header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"A-002\",\"projectId\":9901,\"spaceType\":\"OWNERSHIP\",\"houseId\":9901,\"status\":\"SOLD\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.code").value("A-002"))
                .andExpect(jsonPath("$.data.space_type").value("OWNERSHIP"));

        // 相同编号重复 → 409
        mockMvc.perform(post("/api/admin/parking/spaces").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"A-002\",\"projectId\":9901}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40902));

        // 绑定车辆后禁止删除
        createVehicle("京B11111", "OWNER", HOUSE, null);
        jdbc.update("update vehicle set space_id = ? where plate_no = '京B11111'", spaceId);
        mockMvc.perform(delete("/api/admin/parking/spaces/" + spaceId).header("Authorization", adminToken))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(42201));
    }

    @Test
    @DisplayName("车辆登记：车牌唯一、格式校验、绑定校验")
    void vehicleRegister() throws Exception {
        long id = createVehicle("京A12345", "OWNER", HOUSE, null);

        mockMvc.perform(get("/api/admin/parking/vehicles/" + id).header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.plate_no").value("京A12345"))
                .andExpect(jsonPath("$.data.vehicle_type").value("OWNER"));

        mockMvc.perform(post("/api/admin/parking/vehicles").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"plateNo\":\"京A12345\",\"vehicleType\":\"OWNER\",\"projectId\":9901,\"houseId\":9901}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40902));

        mockMvc.perform(post("/api/admin/parking/vehicles").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"plateNo\":\"BADPLATE\",\"vehicleType\":\"TEMP\",\"projectId\":9901,\"houseId\":9901}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));

        mockMvc.perform(post("/api/admin/parking/vehicles").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"plateNo\":\"京C12345\",\"vehicleType\":\"OWNER\",\"projectId\":9901}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(1001));
    }

    @Test
    @DisplayName("月租续费：复用 fee_item 生成账单、延长有效期；重复账期跳过")
    void monthlyRenew() throws Exception {
        LocalDate oldValid = LocalDate.now().plusMonths(1);
        long id = createVehicle("沪A88888", "MONTHLY", HOUSE, oldValid);

        mockMvc.perform(post("/api/admin/parking/vehicles/" + id + "/renew").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"months\":2}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.billsCreated").value(2))
                .andExpect(jsonPath("$.data.billsSkipped").value(0))
                .andExpect(jsonPath("$.data.vehicle_type").value("MONTHLY"))
                .andExpect(jsonPath("$.data.valid_until").value(org.hamcrest.Matchers.containsString(
                        oldValid.plusMonths(2).toString().substring(0, 7))));

        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("yyyy-MM");
        String firstPeriod = YearMonth.from(oldValid).plusMonths(1).format(fmt);
        String secondPeriod = YearMonth.from(oldValid).plusMonths(2).format(fmt);
        Map<String, Object> bill = jdbc.queryForMap(
                "select fee_item_id, amount_fen, status from bill where house_id = ? and period = ? and fee_item_id = 6",
                HOUSE, firstPeriod);
        assertThat(((Number) bill.get("amount_fen")).longValue()).isEqualTo(15000L);
        assertThat(bill.get("status")).isEqualTo("PENDING");
        Integer bills = jdbc.queryForObject(
                "select count(*) from bill where house_id = ? and fee_item_id = 6 and period in (?, ?)",
                Integer.class, HOUSE, firstPeriod, secondPeriod);
        assertThat(bills).isEqualTo(2);

        Integer audits = jdbc.queryForObject(
                "select count(*) from audit_logs where action = 'PARKING_RENEW' and target = ?",
                Integer.class, "vehicle:" + id);
        assertThat(audits).isEqualTo(1);
    }

    @Test
    @DisplayName("月租到期自动降级临停（定时任务同逻辑）")
    void expiredMonthlyDowngrades() throws Exception {
        long id = createVehicle("粤A10001", "MONTHLY", HOUSE, LocalDate.now().minusDays(1));

        mockMvc.perform(post("/api/admin/parking/vehicles/downgrade").header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.downgraded").value(org.hamcrest.Matchers.greaterThanOrEqualTo(1)));

        String type = jdbc.queryForObject("select vehicle_type from vehicle where id = ?", String.class, id);
        assertThat(type).isEqualTo("TEMP");
    }

    @Test
    @DisplayName("计费规则配置 + 临停入场/出场计费；月租车出场 0 元")
    void feeRuleAndEntryExit() throws Exception {
        mockMvc.perform(put("/api/admin/parking/rules").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"projectId\":9901,\"freeMinutes\":30,\"hourlyFeeFen\":500,\"dailyCapFen\":5000}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.free_minutes").value(30))
                .andExpect(jsonPath("$.data.hourly_fee_fen").value(500));

        long tempId = createVehicle("苏A77777", "TEMP", HOUSE, null);
        long monthlyId = createVehicle("苏A66666", "MONTHLY", HOUSE, LocalDate.now().plusDays(10));

        // 临停入场
        String entryBody = mockMvc.perform(post("/api/admin/parking/entries").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"plateNo\":\"苏A77777\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("IN_PARKING"))
                .andReturn().getResponse().getContentAsString();
        long entryId = Long.parseLong(entryBody.replaceAll(".*\"id\":(\\d+).*", "$1"));

        // 模拟停 2 小时：免费 30 分钟，剩 90 分钟 → 2 小时 × 5 元 = 10 元
        jdbc.update("update parking_entry_log set entry_at = date_sub(now(), interval 120 minute) where id = ?", entryId);
        mockMvc.perform(post("/api/admin/parking/entries/" + entryId + "/exit").header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("EXITED"))
                .andExpect(jsonPath("$.data.fee_fen").value(1000));

        // 月租车入场/出场 0 元
        String mEntry = mockMvc.perform(post("/api/admin/parking/entries").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"plateNo\":\"苏A66666\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        long mEntryId = Long.parseLong(mEntry.replaceAll(".*\"id\":(\\d+).*", "$1"));
        mockMvc.perform(post("/api/admin/parking/entries/" + mEntryId + "/exit").header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.fee_fen").value(0));

        mockMvc.perform(get("/api/admin/parking/entries").param("plateNo", "苏A77777")
                        .header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.list[0].fee_fen").value(1000));

        // 重复入场（已在场）→ 409
        mockMvc.perform(post("/api/admin/parking/entries").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"plateNo\":\"苏A77777\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/admin/parking/entries").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"plateNo\":\"苏A77777\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("员工只看本小区车位；住户无权访问")
    void scopeAndPermission() throws Exception {
        createSpace("A-001");
        jdbc.update("insert into parking_space (code, project_id, space_type, status) values ('B-001', 9902, 'RENT', 'FREE')");

        mockMvc.perform(get("/api/admin/parking/spaces").header("Authorization", staffToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.list[0].code").value("A-001"));

        mockMvc.perform(get("/api/admin/parking/spaces").header("Authorization", residentToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));
    }
}

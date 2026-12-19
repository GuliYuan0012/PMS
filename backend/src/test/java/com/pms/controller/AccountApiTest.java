package com.pms.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

/** 余额账户：充值（payment）、抵扣（事务/账单同步/流水）、退款、流水查询、出账自动抵扣。 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@TestPropertySource(properties = "app.upload-dir=target/test-uploads")
class AccountApiTest {

    private static final long PROJECT = 10601L;
    private static final long HOUSE = 10601L;
    private static final long OWNER = 10611L;
    private static final long STAFF = 10605L;
    private static final long ADMIN = 10606L;

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenProvider tokenProvider;
    @Autowired private JdbcTemplate jdbc;

    private String adminToken;
    private String staffToken;
    private String residentToken;

    @BeforeEach
    void setUp() {
        jdbc.update("INSERT IGNORE INTO permissions (code, module, action, description) VALUES "
                + "('account:read','account','read','查看账户'),('account:manage','account','manage','管理账户'),"
                + "('bill:generate','bill','generate','出账')");
        jdbc.update("INSERT IGNORE INTO role_permissions (role, permission_code) VALUES "
                + "('STAFF','account:read'),('STAFF','account:manage'),('ADMIN','account:read'),('ADMIN','account:manage'),"
                + "('STAFF','bill:generate')");
        jdbc.update("INSERT IGNORE INTO fee_item (id, name, charge_type, unit_price_fen, enabled) VALUES "
                + "(1, '物业费', 'AREA', 250, 1), (2, '电梯运行费', 'AREA', 80, 1)");
        jdbc.update("INSERT INTO fee_item (name, charge_type, unit_price_fen, enabled) "
                + "SELECT '账户充值', 'FIXED', 0, 1 FROM DUAL WHERE NOT EXISTS (SELECT 1 FROM fee_item WHERE name = '账户充值')");
        jdbc.update("INSERT IGNORE INTO project (id, name, address, area, building_count, status) VALUES "
                + "(10601,'余额测试小区','余额路',1000,1,'ENABLED'), (10602,'余额测试小区B','余额路',1000,1,'ENABLED')");
        jdbc.update("INSERT IGNORE INTO house (id, project_id, building_no, unit_no, room_no, area, status) "
                + "VALUES (10601, 10601, '余栋', '1', '101', 100, 'OCCUPIED')");
        jdbc.update("INSERT IGNORE INTO sys_user (id, phone, password, real_name, user_type, status, created_at) "
                + "VALUES (10611, '13900010611', 'x', '余额测试业主', 'RESIDENT', 'ACTIVE', NOW())");
        jdbc.update("INSERT IGNORE INTO resident (id, house_id, user_id, role, status, start_date) "
                + "VALUES (10701, 10601, 10611, 'OWNER', 'ACTIVE', '2025-01-01')");
        jdbc.update("INSERT IGNORE INTO sys_user (id, phone, password, real_name, user_type, staff_role, status, project_id, created_at) "
                + "VALUES (?, '13900010605', 'x', '余额测试员工', 'STAFF', 'MANAGER', 'ACTIVE', ?, NOW())", STAFF, PROJECT);
        jdbc.update("INSERT IGNORE INTO sys_user (id, phone, password, real_name, user_type, status, created_at) "
                + "VALUES (?, '13900010606', 'x', '余额测试超管', 'ADMIN', 'ACTIVE', NOW())", ADMIN);

        adminToken = bearer(ADMIN, "ADMIN", null);
        staffToken = bearer(STAFF, "STAFF", "MANAGER");
        residentToken = bearer(OWNER, "RESIDENT", null);
    }

    private String bearer(long id, String role, String staffRole) {
        return "Bearer " + tokenProvider.createToken(new UserPrincipal(id, "1390000" + id, role, staffRole));
    }

    private long createAccount() throws Exception {
        MvcResult r = mockMvc.perform(post("/api/admin/accounts").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"houseId\":10601}"))
                .andExpect(status().isOk())
                .andReturn();
        return Long.parseLong(r.getResponse().getContentAsString().replaceAll(".*\"id\":(\\d+).*", "$1"));
    }

    private long recharge(long accountId, long amount) throws Exception {
        MvcResult r = mockMvc.perform(post("/api/admin/accounts/" + accountId + "/recharge")
                        .header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"amountFen\":" + amount + "}"))
                .andExpect(status().isOk())
                .andReturn();
        String body = r.getResponse().getContentAsString();
        return Long.parseLong(body.replaceAll(".*\"billId\":(\\d+).*", "$1"));
    }

    private long insertBill(long amountFen, String period) {
        jdbc.update("INSERT INTO bill (house_id, fee_item_id, `period`, amount_fen, paid_fen, snapshot_area, "
                        + "snapshot_price_fen, due_date, status) VALUES (10601, 1, ?, ?, 0, 100, 250, '2030-12-31', 'PENDING')",
                period, amountFen);
        return jdbc.queryForObject("select max(id) from bill where house_id = 10601", Long.class);
    }

    @Test
    @DisplayName("充值：生成 payment + 充值账单；余额增加；流水关联 bill/payment；余额不为负")
    void recharge() throws Exception {
        long accountId = createAccount();
        long billId = recharge(accountId, 100000);

        mockMvc.perform(get("/api/admin/accounts/" + accountId).header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.balance_fen").value(100000))
                .andExpect(jsonPath("$.data.last_changed_at").isNotEmpty());

        String feeName = jdbc.queryForObject(
                "select f.name from bill b join fee_item f on f.id = b.fee_item_id where b.id = ?", String.class, billId);
        String billStatus = jdbc.queryForObject("select status from bill where id = ?", String.class, billId);
        assertThat(feeName).isEqualTo("账户充值");
        assertThat(billStatus).isEqualTo("PAID");
        Integer payments = jdbc.queryForObject(
                "select count(*) from payment where bill_id = ? and status = 'SUCCESS'", Integer.class, billId);
        assertThat(payments).isEqualTo(1);

        mockMvc.perform(get("/api/admin/accounts/" + accountId + "/flows").header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.list[0].flow_type").value("RECHARGE"))
                .andExpect(jsonPath("$.data.list[0].direction").value("IN"))
                .andExpect(jsonPath("$.data.list[0].amount_fen").value(100000))
                .andExpect(jsonPath("$.data.list[0].balance_after_fen").value(100000))
                .andExpect(jsonPath("$.data.list[0].bill_id").value((int) billId))
                .andExpect(jsonPath("$.data.list[0].payment_id").isNumber());

        // 余额不允许为负：抵扣超过余额 → 42201
        long billId2 = insertBill(200000, "2030-01");
        mockMvc.perform(post("/api/admin/accounts/" + accountId + "/deduct").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"billId\":" + billId2 + ",\"amountFen\":150000}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(42201));
        Integer balance = jdbc.queryForObject(
                "select balance_fen from account_balance where id = ?", Integer.class, accountId);
        assertThat(balance).isEqualTo(100000);
    }

    @Test
    @DisplayName("抵扣：自动抵扣结清账单；部分抵扣为 PARTIAL；流水/payment 关联可追溯")
    void deductSyncsBill() throws Exception {
        long accountId = createAccount();
        recharge(accountId, 100000);
        long billId = insertBill(15000, "2030-02");

        mockMvc.perform(post("/api/admin/accounts/" + accountId + "/deduct").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"billId\":" + billId + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.deductedFen").value(15000))
                .andExpect(jsonPath("$.data.billStatus").value("PAID"))
                .andExpect(jsonPath("$.data.balanceFen").value(85000))
                .andExpect(jsonPath("$.data.paymentId").isNumber())
                .andExpect(jsonPath("$.data.flowId").isNumber());

        Map<String, Object> bill = jdbc.queryForMap("select paid_fen, status from bill where id = ?", billId);
        assertThat(((Number) bill.get("paid_fen")).longValue()).isEqualTo(15000L);
        assertThat(bill.get("status")).isEqualTo("PAID");

        // 部分抵扣
        long bill2 = insertBill(20000, "2030-03");
        mockMvc.perform(post("/api/admin/accounts/" + accountId + "/deduct").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"billId\":" + bill2 + ",\"amountFen\":5000}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.billStatus").value("PARTIAL"))
                .andExpect(jsonPath("$.data.balanceFen").value(80000));

        Map<String, Object> bill2Row = jdbc.queryForMap("select paid_fen, status from bill where id = ?", bill2);
        assertThat(((Number) bill2Row.get("paid_fen")).longValue()).isEqualTo(5000L);
        assertThat(bill2Row.get("status")).isEqualTo("PARTIAL");

        mockMvc.perform(post("/api/admin/accounts/" + accountId + "/deduct").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"billId\":" + bill2 + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.billStatus").value("PAID"))
                .andExpect(jsonPath("$.data.balanceFen").value(65000));

        // 流水可追溯 payment/bill
        mockMvc.perform(get("/api/admin/accounts/flows").param("billId", String.valueOf(bill2))
                        .header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(2))
                .andExpect(jsonPath("$.data.list[0].flow_type").value("DEDUCT"))
                .andExpect(jsonPath("$.data.list[0].bill_id").value((int) bill2))
                .andExpect(jsonPath("$.data.list[0].payment_id").isNumber());
    }

    @Test
    @DisplayName("退款：生成 REFUNDED payment 流水并扣减余额；余额不足 42201")
    void refund() throws Exception {
        long accountId = createAccount();
        long billId = recharge(accountId, 50000);

        mockMvc.perform(post("/api/admin/accounts/" + accountId + "/refund").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amountFen\":10000,\"remark\":\"业主申请退款\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.balance_fen").value(40000))
                .andExpect(jsonPath("$.data.paymentId").isNumber());

        Long paymentId = jdbc.queryForObject(
                "select payment_id from account_flow where account_id = ? and flow_type = 'REFUND'", Long.class, accountId);
        Map<String, Object> p = jdbc.queryForMap("select bill_id, status, amount_fen from payment where id = ?", paymentId);
        assertThat(p.get("status")).isEqualTo("REFUNDED");
        assertThat(((Number) p.get("amount_fen")).longValue()).isEqualTo(10000L);
        assertThat(((Number) p.get("bill_id")).longValue()).isEqualTo(billId);

        mockMvc.perform(post("/api/admin/accounts/" + accountId + "/refund").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"amountFen\":999999}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(42201));
    }

    @Test
    @DisplayName("出账时可选用余额：useBalance=true 自动抵扣新账单")
    void generateUseBalance() throws Exception {
        long accountId = createAccount();
        recharge(accountId, 100000);

        mockMvc.perform(post("/api/admin/bills/generate").header("Authorization", staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"period\":\"2031-01\",\"feeItemId\":2,\"useBalance\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.inserted").value(1))
                .andExpect(jsonPath("$.data.deducted").value(1));

        Map<String, Object> bill = jdbc.queryForMap(
                "select amount_fen, paid_fen, status from bill where house_id = 10601 and fee_item_id = 2 and period = '2031-01'");
        // 100 ㎡ × 80 分 = 8000 分，余额充足 → 全额抵扣
        assertThat(((Number) bill.get("amount_fen")).longValue()).isEqualTo(8000L);
        assertThat(((Number) bill.get("paid_fen")).longValue()).isEqualTo(8000L);
        assertThat(bill.get("status")).isEqualTo("PAID");
        Long balance = jdbc.queryForObject(
                "select balance_fen from account_balance where id = ?", Long.class, accountId);
        assertThat(balance).isEqualTo(92000L);

        Long deductFlow = jdbc.queryForObject(
                "select count(*) from account_flow where account_id = ? and flow_type = 'DEDUCT' and bill_id = "
                        + "(select id from bill where house_id = 10601 and fee_item_id = 2 and period = '2031-01')",
                Long.class, accountId);
        assertThat(deductFlow).isEqualTo(1L);
    }

    @Test
    @DisplayName("员工只看本小区账户；住户无权访问")
    void scopeAndPermission() throws Exception {
        createAccount();
        jdbc.update("INSERT IGNORE INTO sys_user (id, phone, password, real_name, user_type, status, created_at) "
                + "VALUES (10612, '13900010612', 'x', 'B小区业主', 'RESIDENT', 'ACTIVE', NOW())");
        jdbc.update("insert into account_balance (project_id, owner_id, balance_fen) values (10602, 10612, 0)");

        mockMvc.perform(get("/api/admin/accounts").header("Authorization", staffToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1));

        mockMvc.perform(get("/api/admin/accounts").header("Authorization", residentToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));
    }
}

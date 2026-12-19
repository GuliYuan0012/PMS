package com.pms.controller;

import static org.assertj.core.api.Assertions.assertThat;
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

/** 发票：缴费后申请（金额/重复约束）、开票（发票号唯一）、作废后可重新申请、按业主/状态查询、越权。 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@TestPropertySource(properties = "app.upload-dir=target/test-uploads")
class InvoiceApiTest {

    private static final long PROJECT = 10801L;
    private static final long HOUSE = 10801L;
    private static final long OWNER = 10811L;
    private static final long OTHER = 10812L;
    private static final long STAFF = 10805L;
    private static final long ADMIN = 10806L;
    private static final long BILL = 10801L;
    private static final long PAYMENT = 10801L;

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenProvider tokenProvider;
    @Autowired private JdbcTemplate jdbc;

    private String ownerToken;
    private String otherToken;
    private String adminToken;
    private String staffToken;

    @BeforeEach
    void setUp() {
        jdbc.update("INSERT IGNORE INTO permissions (code, module, action, description) VALUES "
                + "('invoice:read','invoice','read','查看发票'),('invoice:apply','invoice','apply','申请开票'),"
                + "('invoice:manage','invoice','manage','开票/作废')");
        jdbc.update("INSERT IGNORE INTO role_permissions (role, permission_code) VALUES "
                + "('RESIDENT','invoice:read'),('RESIDENT','invoice:apply'),"
                + "('STAFF','invoice:read'),('STAFF','invoice:manage'),('ADMIN','invoice:read'),('ADMIN','invoice:manage')");
        jdbc.update("INSERT IGNORE INTO fee_item (id, name, charge_type, unit_price_fen, enabled) VALUES (1, '物业费', 'AREA', 250, 1)");
        jdbc.update("INSERT IGNORE INTO project (id, name, address, area, building_count, status) VALUES "
                + "(10801,'发票测试小区','发票路',1000,1,'ENABLED'), (10802,'发票测试小区B','发票路',1000,1,'ENABLED')");
        jdbc.update("INSERT IGNORE INTO house (id, project_id, building_no, unit_no, room_no, area, status) "
                + "VALUES (10801, 10801, '票栋', '1', '101', 90, 'OCCUPIED')");
        jdbc.update("INSERT IGNORE INTO sys_user (id, phone, password, real_name, user_type, status, created_at) VALUES "
                + "(10811, '13900010811', 'x', '发票测试业主', 'RESIDENT', 'ACTIVE', NOW()), "
                + "(10812, '13900010812', 'x', '发票测试他人', 'RESIDENT', 'ACTIVE', NOW())");
        jdbc.update("INSERT IGNORE INTO sys_user (id, phone, password, real_name, user_type, staff_role, status, project_id, created_at) "
                + "VALUES (?, '13900010805', 'x', '发票测试员工', 'STAFF', 'MANAGER', 'ACTIVE', ?, NOW())", STAFF, PROJECT);
        jdbc.update("INSERT IGNORE INTO sys_user (id, phone, password, real_name, user_type, status, created_at) "
                + "VALUES (?, '13900010806', 'x', '发票测试超管', 'ADMIN', 'ACTIVE', NOW())", ADMIN);

        // 账单一笔 + 已成功缴费一笔
        jdbc.update("INSERT IGNORE INTO bill (id, house_id, fee_item_id, `period`, amount_fen, paid_fen, snapshot_area, "
                + "snapshot_price_fen, due_date, status) VALUES (10801, 10801, 1, '2040-01', 10000, 10000, 90, 250, '2040-01-31', 'PAID')");
        jdbc.update("INSERT IGNORE INTO payment (id, bill_id, payer_id, channel, trade_no, amount_fen, status, paid_at, remark) "
                + "VALUES (10801, 10801, 10811, 'WECHAT', 'INV-T-10801', 10000, 'SUCCESS', NOW(), '测试缴费')");
        // 未支付成功的一笔
        jdbc.update("INSERT IGNORE INTO payment (id, bill_id, payer_id, channel, trade_no, amount_fen, status, remark) "
                + "VALUES (10802, 10801, 10811, 'WECHAT', 'INV-T-10802', 5000, 'PENDING', '进行中')");

        ownerToken = bearer(OWNER, "RESIDENT", null);
        otherToken = bearer(OTHER, "RESIDENT", null);
        adminToken = bearer(ADMIN, "ADMIN", null);
        staffToken = bearer(STAFF, "STAFF", "MANAGER");
    }

    private String bearer(long id, String role, String staffRole) {
        return "Bearer " + tokenProvider.createToken(new UserPrincipal(id, "1390000" + id, role, staffRole));
    }

    private long apply(String token, long paymentId, String title, String type, String taxNo, Long amount) throws Exception {
        String body = "{\"paymentId\":" + paymentId + ",\"title\":\"" + title + "\",\"invoiceType\":\"" + type + "\""
                + (taxNo == null ? "" : ",\"taxNo\":\"" + taxNo + "\"")
                + (amount == null ? "" : ",\"amountFen\":" + amount) + "}";
        MvcResult r = mockMvc.perform(post("/api/invoices").header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andReturn();
        return Long.parseLong(r.getResponse().getContentAsString().replaceAll(".*\"id\":(\\d+).*", "$1"));
    }

    @Test
    @DisplayName("缴费后申请开票；同一 payment 不可重复；金额不得超缴费额；未缴费成功不可申请")
    void applyAndConstraints() throws Exception {
        long id = apply(ownerToken, PAYMENT, "发票测试业主", "NORMAL", null, null);

        mockMvc.perform(get("/api/invoices/my").header("Authorization", ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.list[0].status").value("PENDING"))
                .andExpect(jsonPath("$.data.list[0].amount_fen").value(10000))
                .andExpect(jsonPath("$.data.list[0].payment_id").value((int) PAYMENT))
                .andExpect(jsonPath("$.data.list[0].bill_id").value((int) BILL))
                .andExpect(jsonPath("$.data.list[0].house_id").value((int) HOUSE));

        // 重复申请 → 409/40902
        mockMvc.perform(post("/api/invoices").header("Authorization", ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paymentId\":10801,\"title\":\"重复\",\"invoiceType\":\"NORMAL\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40902));

        // 其他住户为别人的缴费申请 → 403
        mockMvc.perform(post("/api/invoices").header("Authorization", otherToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paymentId\":10801,\"title\":\"他人\",\"invoiceType\":\"NORMAL\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));

        // 未支付成功 → 42201
        mockMvc.perform(post("/api/invoices").header("Authorization", ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paymentId\":10802,\"title\":\"未成功\",\"invoiceType\":\"NORMAL\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(42201));

        // 金额超过缴费额 → 42201
        mockMvc.perform(post("/api/invoices").header("Authorization", ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paymentId\":10801,\"title\":\"超额\",\"amountFen\":20000}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(42201));

        // 专票缺税号 → 40001（先作废已有发票，避免触发重复校验）
        mockMvc.perform(post("/api/admin/invoices/" + id + "/cancel").header("Authorization", adminToken))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/invoices").header("Authorization", ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paymentId\":10801,\"title\":\"专票\",\"invoiceType\":\"SPECIAL\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
    }

    @Test
    @DisplayName("金额超过缴费额（作废后重新申请）→ 42201")
    void amountExceedsPayment() throws Exception {
        long id = apply(ownerToken, PAYMENT, "测试", "NORMAL", null, null);
        mockMvc.perform(post("/api/admin/invoices/" + id + "/cancel").header("Authorization", adminToken))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/invoices").header("Authorization", ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paymentId\":10801,\"title\":\"超额\",\"amountFen\":10001}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(42201));
    }

    @Test
    @DisplayName("开票：PENDING → ISSUED，发票号唯一；作废后可重新申请，旧发票保留 CANCELED")
    void issueAndCancel() throws Exception {
        long id = apply(ownerToken, PAYMENT, "发票测试业主", "SPECIAL", "91110000MA01234567", 10000L);

        mockMvc.perform(post("/api/admin/invoices/" + id + "/issue").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"invoiceNo\":\"FP-2026-0001\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("ISSUED"))
                .andExpect(jsonPath("$.data.invoice_no").value("FP-2026-0001"))
                .andExpect(jsonPath("$.data.issued_at").isNotEmpty());

        // 重复开票 → 409/2001
        mockMvc.perform(post("/api/admin/invoices/" + id + "/issue").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"invoiceNo\":\"FP-2026-0002\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(2001));

        // 作废
        mockMvc.perform(post("/api/admin/invoices/" + id + "/cancel").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"remark\":\"抬头有误\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CANCELED"))
                .andExpect(jsonPath("$.data.canceled_at").isNotEmpty());

        // 作废后可重新申请同一 payment
        long newId = apply(ownerToken, PAYMENT, "发票测试业主", "NORMAL", null, null);
        assertThat(newId).isNotEqualTo(id);
        mockMvc.perform(get("/api/invoices/my").param("status", "CANCELED").header("Authorization", ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.list[0].id").value((int) id));

        // 发票号唯一：再申请一张（用另一 payment 不可行，直接插一条 PENDING 验证）
        jdbc.update("insert into invoice (project_id, payment_id, bill_id, owner_id, house_id, title, amount_fen, invoice_type, status) "
                + "values (10801, 10802, 10801, 10811, 10801, '测试2', 5000, 'NORMAL', 'PENDING')");
        Long id2 = jdbc.queryForObject("select max(id) from invoice", Long.class);
        mockMvc.perform(post("/api/admin/invoices/" + id2 + "/issue").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"invoiceNo\":\"FP-2026-0001\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40902));

        // 已作废不可重复作废
        mockMvc.perform(post("/api/admin/invoices/" + id + "/cancel").header("Authorization", adminToken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(2001));
    }

    @Test
    @DisplayName("管理端按业主/状态查询；住户 MY 只看自己；越权详情 403")
    void queriesAndScope() throws Exception {
        long id = apply(ownerToken, PAYMENT, "发票测试业主", "NORMAL", null, null);

        mockMvc.perform(get("/api/admin/invoices").param("ownerId", String.valueOf(OWNER))
                        .param("status", "PENDING").header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.list[0].id").value((int) id))
                .andExpect(jsonPath("$.data.list[0].owner_name").value("发票测试业主"));

        mockMvc.perform(get("/api/admin/invoices").param("ownerId", String.valueOf(OTHER))
                        .header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(0));

        mockMvc.perform(get("/api/invoices/my").header("Authorization", otherToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(0));

        mockMvc.perform(get("/api/invoices/" + id).header("Authorization", otherToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));

        // 住户调用管理端 → 403
        mockMvc.perform(get("/api/admin/invoices").header("Authorization", ownerToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));

        // 员工按本小区查询
        mockMvc.perform(get("/api/admin/invoices").header("Authorization", staffToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1));
    }
}

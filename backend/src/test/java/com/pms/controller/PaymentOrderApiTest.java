package com.pms.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.pms.security.JwtTokenProvider;
import com.pms.security.UserPrincipal;
import com.pms.service.PaymentOrderService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;
import org.assertj.core.api.Assertions;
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

/**
 * 订单（支付流水）接口测试：买家=住户，卖家=物业财务，商品=账单。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@TestPropertySource(properties = "app.upload-dir=target/test-uploads")
class PaymentOrderApiTest {

    private static final long BUYER_A = 501L;
    private static final long BUYER_B = 502L;
    private static final long STAFF_ID = 601L;

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenProvider tokenProvider;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PaymentOrderService paymentOrderService;

    private String buyerA;
    private String buyerB;
    private String staff;

    /** 房屋 2 的业主，用于越权测试。 */
    private String buyerC;
    private long billId;

    @BeforeEach
    void setUp() {
        buyerA = "Bearer " + tokenProvider.createToken(new UserPrincipal(BUYER_A, "5000001", "RESIDENT", null));
        buyerB = "Bearer " + tokenProvider.createToken(new UserPrincipal(BUYER_B, "5000002", "RESIDENT", null));
        staff = "Bearer " + tokenProvider.createToken(new UserPrincipal(STAFF_ID, "6000001", "STAFF", "FINANCE"));
        buyerC = "Bearer " + tokenProvider.createToken(new UserPrincipal(503L, "5000003", "RESIDENT", null));
        seedPermissions();
        seedProperties();
        billId = insertBill("PENDING");
    }

    /** 房屋 1：501 是业主、502 是家庭成员；房屋 2 属于 503（用于越权测试）。 */
    private void seedProperties() {
        jdbc.update("INSERT IGNORE INTO house (id, building_no, unit_no, room_no, area, status) "
                + "VALUES (1,'8','1','101',?,'NORMAL')", new java.math.BigDecimal("100.00"));
        jdbc.update("INSERT IGNORE INTO house (id, building_no, unit_no, room_no, area, status) "
                + "VALUES (2,'8','1','102',?,'NORMAL')", new java.math.BigDecimal("100.00"));
        jdbc.update("INSERT IGNORE INTO resident (house_id, user_id, role, status, start_date) "
                + "VALUES (1, 501, 'OWNER', 'ACTIVE', '2025-01-01')");
        jdbc.update("INSERT IGNORE INTO resident (house_id, user_id, role, status, start_date) "
                + "VALUES (1, 502, 'FAMILY', 'ACTIVE', '2025-01-01')");
        jdbc.update("INSERT IGNORE INTO resident (house_id, user_id, role, status, start_date) "
                + "VALUES (2, 503, 'OWNER', 'ACTIVE', '2025-01-01')");
    }
    private void seedPermissions() {
        insertPerm("RESIDENT", "bill:pay");
        insertPerm("RESIDENT", "bill:read");
        insertPerm("STAFF", "bill:collect");
        insertPerm("STAFF", "bill:read_all");
    }

    private void insertPerm(String role, String code) {
        jdbc.update("INSERT INTO permissions (code, module, action, description) "
                        + "SELECT ?, SUBSTRING_INDEX(?, ':', 1), SUBSTRING_INDEX(?, ':', -1), ? "
                        + "WHERE NOT EXISTS (SELECT 1 FROM permissions WHERE code = ?)",
                code, code, code, "测试权限", code);
        jdbc.update("INSERT IGNORE INTO role_permissions (role, permission_code) VALUES (?, ?)", role, code);
    }

    /** 账单序号：每次插入使用递增的唯一账期（年份 2000+seq），避免随机数碰撞导致 uk_active_bill 重复。 */
    private static final java.util.concurrent.atomic.AtomicInteger BILL_SEQ =
            new java.util.concurrent.atomic.AtomicInteger(0);

    /** 插入一套账单；period 为独立 fixture 的唯一账期。 */
    private long insertBill(String status) {
        String period = String.format("%04d-01", 2000 + BILL_SEQ.getAndIncrement());
        jdbc.update("INSERT INTO bill (house_id, fee_item_id, `period`, amount_fen, paid_fen, "
                        + "snapshot_area, snapshot_price_fen, due_date, status) VALUES (?,?,?,?,?,?,?,?,?)",
                1L, 1L, period, 10000L, 0L, new BigDecimal("100.00"), 100L,
                LocalDate.of(2026, 12, 31), status);
        return jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }

    // ---------- 发起意向 ----------

    @Test
    @DisplayName("发起意向：正常返回 PENDING 订单")
    void create_ok() throws Exception {
        mockMvc.perform(post("/api/bills/" + billId + "/payments").header("Authorization", buyerA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.status").value("PENDING"))
                .andExpect(jsonPath("$.data.amountFen").value(10000));
    }

    @Test
    @DisplayName("发起意向：本人房屋账单返回 200")
    void create_ownHouseOk() throws Exception {
        mockMvc.perform(post("/api/bills/" + billId + "/payments").header("Authorization", buyerA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
    }

    @Test
    @DisplayName("发起意向：他人房屋账单返回 403 / 1003（IDOR 已堵）")
    void create_otherHouseForbidden() throws Exception {
        // buyerC 是房屋 2 的业主，账单属于房屋 1
        mockMvc.perform(post("/api/bills/" + billId + "/payments").header("Authorization", buyerC))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003))
                .andExpect(jsonPath("$.data").doesNotExist());
    }

    @Test
    @DisplayName("发起意向：账单已缴清返回 42201")
    void create_billNotPayable() throws Exception {
        long paidBill = insertBill("PAID");
        mockMvc.perform(post("/api/bills/" + paidBill + "/payments").header("Authorization", buyerA))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(42201));
    }

    @Test
    @DisplayName("发起意向：物业员工不能作为买家返回 403 + 1003")
    void create_staffForbidden() throws Exception {
        mockMvc.perform(post("/api/bills/" + billId + "/payments").header("Authorization", staff))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));
    }

    @Test
    @DisplayName("发起意向：同一买家重复下单返回 409 + 40902")
    void create_duplicate() throws Exception {
        mockMvc.perform(post("/api/bills/" + billId + "/payments").header("Authorization", buyerA))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/bills/" + billId + "/payments").header("Authorization", buyerA))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40902));
    }

    // ---------- 核心场景：两个买家同时下单 ----------

    @Test
    @DisplayName("两个买家先后下单，卖家确认其一后另一笔自动取消")
    void confirm_cancelsOthers() throws Exception {
        MvcResult r1 = mockMvc.perform(post("/api/bills/" + billId + "/payments").header("Authorization", buyerA))
                .andExpect(status().isOk()).andReturn();
        long pay1 = idOf(r1);
        MvcResult r2 = mockMvc.perform(post("/api/bills/" + billId + "/payments").header("Authorization", buyerB))
                .andExpect(status().isOk()).andReturn();
        long pay2 = idOf(r2);

        mockMvc.perform(post("/api/admin/payments/" + pay1 + "/confirm").header("Authorization", staff))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("SUCCESS"));

        // 另一笔自动取消
        mockMvc.perform(get("/api/payments/" + pay2).header("Authorization", buyerB))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CANCELED"));

        // 账单已缴清
        String billStatus = jdbc.queryForObject("SELECT status FROM bill WHERE id = ?", String.class, billId);
        Assertions.assertThat(billStatus).isEqualTo("PAID");
    }

    @Test
    @DisplayName("卖家确认：重复确认返回 409 + 2001")
    void confirm_illegalTransition() throws Exception {
        long pay = createPayment(buyerA);
        mockMvc.perform(post("/api/admin/payments/" + pay + "/confirm").header("Authorization", staff))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/admin/payments/" + pay + "/confirm").header("Authorization", staff))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(2001));
    }

    @Test
    @DisplayName("卖家驳回：不填理由返回 400 + 1001")
    void reject_withoutReason() throws Exception {
        long pay = createPayment(buyerA);
        mockMvc.perform(post("/api/admin/payments/" + pay + "/reject")
                        .header("Authorization", staff)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"  \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(1001));
    }

    @Test
    @DisplayName("卖家驳回：填理由后订单变 FAILED")
    void reject_ok() throws Exception {
        long pay = createPayment(buyerA);
        mockMvc.perform(post("/api/admin/payments/" + pay + "/reject")
                        .header("Authorization", staff)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"金额不符\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("FAILED"));
    }

    @Test
    @DisplayName("买家取消：PENDING 变 CANCELED")
    void cancel_ok() throws Exception {
        long pay = createPayment(buyerA);
        mockMvc.perform(post("/api/payments/" + pay + "/cancel").header("Authorization", buyerA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CANCELED"));
    }

    @Test
    @DisplayName("买家取消他人订单返回 403 + 1003")
    void cancel_otherForbidden() throws Exception {
        long pay = createPayment(buyerA);
        mockMvc.perform(post("/api/payments/" + pay + "/cancel").header("Authorization", buyerB))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));
    }

    @Test
    @DisplayName("买家确认完成：SUCCESS 变 COMPLETED")
    void complete_ok() throws Exception {
        long pay = createPayment(buyerA);
        mockMvc.perform(post("/api/admin/payments/" + pay + "/confirm").header("Authorization", staff))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/payments/" + pay + "/complete").header("Authorization", buyerA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("COMPLETED"));
    }

    // ---------- 我的订单 / 详情 ----------

    @Test
    @DisplayName("我的订单：买家视角只返回自己的")
    void myOrders_buyer() throws Exception {
        createPayment(buyerA);
        long payB = createPayment(buyerB);
        mockMvc.perform(get("/api/payments/my").param("role", "buyer").header("Authorization", buyerA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.list[?(@.id == " + payB + ")]").doesNotExist());
    }

    @Test
    @DisplayName("我的订单：住户查卖家视角返回 403 + 1003")
    void myOrders_sellerForbidden() throws Exception {
        mockMvc.perform(get("/api/payments/my").param("role", "seller").header("Authorization", buyerA))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));
    }

    @Test
    @DisplayName("订单详情：非买卖双方返回 403 + 1003")
    void detail_forbidden() throws Exception {
        long pay = createPayment(buyerA);
        mockMvc.perform(get("/api/payments/" + pay).header("Authorization", buyerB))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));
    }

    // ---------- 定时任务 ----------

    @Test
    @DisplayName("超时任务：48 小时未确认的订单被取消")
    void expireStale_cancelsOldOrders() {
        jdbc.update("INSERT INTO payment (bill_id, payer_id, channel, trade_no, amount_fen, status, created_at) "
                        + "VALUES (?,?,?,?,?,?,?)",
                billId, BUYER_A, "BANK", "OLD-" + UUID.randomUUID(), 10000L, "PENDING",
                LocalDateTime.now().minusHours(49));
        int canceled = paymentOrderService.expireStale();
        Assertions.assertThat(canceled).isGreaterThanOrEqualTo(1);
        Integer remain = jdbc.queryForObject(
                "SELECT COUNT(*) FROM payment WHERE bill_id = ? AND status = 'PENDING'", Integer.class, billId);
        Assertions.assertThat(remain).isZero();
    }

    // ---------- helpers ----------

    private long createPayment(String token) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/bills/" + billId + "/payments").header("Authorization", token))
                .andExpect(status().isOk()).andReturn();
        return idOf(result);
    }

    private long idOf(MvcResult result) throws Exception {
        String body = result.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        return Long.parseLong(body.split("\"id\":")[1].split(",")[0]);
    }
}

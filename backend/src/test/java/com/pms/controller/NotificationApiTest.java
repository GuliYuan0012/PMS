package com.pms.controller;

import com.pms.service.NotificationType;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.pms.security.JwtTokenProvider;
import com.pms.service.NotificationService;
import com.pms.security.UserPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

/** 站内通知：出账/派单/评价/合同到期触发、列表筛选、未读数、单条与批量已读、越权。 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@TestPropertySource(properties = "app.upload-dir=target/test-uploads")
class NotificationApiTest {

    private static final long PROJECT = 10901L;
    private static final long HOUSE = 10901L;
    private static final long OWNER = 10911L;
    private static final long OTHER = 10912L;
    private static final long STAFF = 10905L;
    private static final long ADMIN = 10906L;
    private static final long RESIDENT_ROW = 10951L;

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenProvider tokenProvider;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private NotificationService notificationService;
    @Value("${app.sms.enabled:false}") private boolean smsEnabled;

    private String ownerToken;
    private String otherToken;
    private String adminToken;
    private String staffToken;

    @BeforeEach
    void setUp() {
        jdbc.update("INSERT IGNORE INTO permissions (code, module, action, description) VALUES "
                + "('notification:read','notification','read','查看消息'),('bill:generate','bill','generate','出账'),"
                + "('order:submit','order','submit','提交报修'),('order:assign','order','assign','派单'),"
                + "('order:read','order','read','查看工单'),('review:create','review','create','评价'),"
                + "('lease:manage','lease','manage','管理合同'),('order:pool','order','pool','工单池')");
        jdbc.update("INSERT IGNORE INTO role_permissions (role, permission_code) VALUES "
                + "('RESIDENT','notification:read'),('STAFF','notification:read'),('ADMIN','notification:read'),"
                + "('ADMIN','bill:generate'),('RESIDENT','order:submit'),('ADMIN','order:assign'),"
                + "('RESIDENT','order:read'),('RESIDENT','review:create'),('ADMIN','lease:manage'),('ADMIN','order:pool')");
        jdbc.update("INSERT IGNORE INTO fee_item (id, name, charge_type, unit_price_fen, enabled) VALUES (1, '物业费', 'AREA', 250, 1)");
        jdbc.update("INSERT IGNORE INTO project (id, name, address, area, building_count, status) VALUES "
                + "(10901,'通知测试小区','通知路',1000,1,'ENABLED')");
        jdbc.update("INSERT IGNORE INTO house (id, project_id, building_no, unit_no, room_no, area, status) "
                + "VALUES (10901, 10901, '通栋', '1', '101', 100, 'OCCUPIED')");
        jdbc.update("INSERT IGNORE INTO sys_user (id, phone, password, real_name, user_type, status, created_at) VALUES "
                + "(10911, '13900010911', 'x', '通知测试业主', 'RESIDENT', 'ACTIVE', NOW()), "
                + "(10912, '13900010912', 'x', '通知测试他人', 'RESIDENT', 'ACTIVE', NOW())");
        jdbc.update("INSERT IGNORE INTO sys_user (id, phone, password, real_name, user_type, staff_role, status, project_id, created_at) "
                + "VALUES (?, '13900010905', 'x', '通知测试员工', 'STAFF', 'MANAGER', 'ACTIVE', ?, NOW())", STAFF, PROJECT);
        jdbc.update("INSERT IGNORE INTO sys_user (id, phone, password, real_name, user_type, status, created_at) "
                + "VALUES (?, '13900010906', 'x', '通知测试超管', 'ADMIN', 'ACTIVE', NOW())", ADMIN);
        jdbc.update("INSERT IGNORE INTO resident (id, house_id, user_id, role, status, start_date) "
                + "VALUES (10951, 10901, 10911, 'OWNER', 'ACTIVE', '2025-01-01')");

        ownerToken = bearer(OWNER, "RESIDENT", null);
        otherToken = bearer(OTHER, "RESIDENT", null);
        adminToken = bearer(ADMIN, "ADMIN", null);
        staffToken = bearer(STAFF, "STAFF", "MANAGER");
    }

    private String bearer(long id, String role, String staffRole) {
        return "Bearer " + tokenProvider.createToken(new UserPrincipal(id, "1390000" + id, role, staffRole));
    }

    @Test
    @DisplayName("出账触发通知：房屋业主收到 BILL 通知，关联账单ID")
    void billingTriggersNotification() throws Exception {
        mockMvc.perform(post("/api/admin/bills/generate").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"period\":\"2032-01\",\"feeItemId\":1}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.inserted").value(1));

        Long billId = jdbc.queryForObject("select id from bill where house_id = 10901 and period = '2032-01'", Long.class);
        Integer n = jdbc.queryForObject(
                "select count(*) from notification where user_id = 10911 and type = 'BILL' and biz_id = ?",
                Integer.class, billId);
        assertThat(n).isEqualTo(1);
        mockMvc.perform(get("/api/notifications").param("type", "BILL").header("Authorization", ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.list[0].title").value("新账单已出账"))
                .andExpect(jsonPath("$.data.unreadCount").value(1));
    }

    @Test
    @DisplayName("派单触发通知：报修人被派单后收到 ORDER 通知")
    void dispatchTriggersNotification() throws Exception {
        MvcResult r = mockMvc.perform(post("/api/repair-orders").header("Authorization", ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"houseId\":10901,\"category\":\"WATER\",\"description\":\"水龙头漏水\"}"))
                .andExpect(status().isOk())
                .andReturn();
        long orderId = Long.parseLong(r.getResponse().getContentAsString().replaceAll(".*\"id\":(\\d+).*", "$1"));

        mockMvc.perform(post("/api/admin/repair-orders/" + orderId + "/approve")
                        .param("assigneeId", String.valueOf(STAFF))
                        .header("Authorization", adminToken))
                .andExpect(status().isOk());

        Integer n = jdbc.queryForObject(
                "select count(*) from notification where user_id = 10911 and type = 'ORDER' and biz_id = ?",
                Integer.class, orderId);
        assertThat(n).isEqualTo(1);
        String title = jdbc.queryForObject(
                "select title from notification where user_id = 10911 and biz_id = ? and type = 'ORDER' limit 1",
                String.class, orderId);
        assertThat(title).isEqualTo("报修工单已派单");
    }

    @Test
    @DisplayName("评价触发通知：维修工收到 ORDER 通知")
    void reviewTriggersNotification() throws Exception {
        jdbc.update("INSERT INTO repair_order (id, house_id, creator_id, category, description, urgency, source, "
                + "status, assignee_id, completed_at) VALUES (10991, 10901, 10911, 'WATER', '已修好', 'NORMAL', "
                + "'RESIDENT', 'COMPLETED', ?, NOW())", STAFF);
        jdbc.update("INSERT IGNORE INTO role_permissions (role, permission_code) VALUES ('RESIDENT','review:create')");

        mockMvc.perform(post("/api/repair-orders/10991/reviews").header("Authorization", ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"rating\":5,\"content\":\"很专业\"}"))
                .andExpect(status().isOk());

        Integer n = jdbc.queryForObject(
                "select count(*) from notification where user_id = ? and type = 'ORDER' and biz_id = 10991",
                Integer.class, STAFF);
        assertThat(n).isEqualTo(1);
        String title = jdbc.queryForObject(
                "select title from notification where user_id = ? and biz_id = 10991 and type = 'ORDER' limit 1",
                String.class, STAFF);
        assertThat(title).isEqualTo("收到新评价");
    }

    @Test
    @DisplayName("合同到期触发通知：承租人收到 SYSTEM 通知")
    void leaseExpiryTriggersNotification() throws Exception {
        jdbc.update("INSERT INTO lease_contract (id, project_id, house_id, lessor_name, lessee_resident_id, "
                + "start_date, end_date, rent_fen, deposit_fen, pay_cycle, status) "
                + "VALUES (10981, 10901, 10901, '业主甲', 10951, '2025-01-01', date_sub(curdate(), interval 1 day), "
                + "300000, 0, 'MONTHLY', 'ACTIVE')");

        mockMvc.perform(post("/api/admin/lease/contracts/expiry-check").header("Authorization", adminToken))
                .andExpect(status().isOk());

        Integer n = jdbc.queryForObject(
                "select count(*) from notification where user_id = 10911 and type = 'SYSTEM' and biz_id = 10981",
                Integer.class);
        assertThat(n).isEqualTo(1);
        String title = jdbc.queryForObject(
                "select title from notification where user_id = 10911 and biz_id = 10981 limit 1", String.class);
        assertThat(title).isEqualTo("租赁合同已到期");
    }

    @Test
    @DisplayName("消息列表按类型筛选、未读数、单条已读、批量已读；不能读他人消息")
    void listReadAndBatch() throws Exception {
        jdbc.update("INSERT INTO notification (user_id, type, title, content, biz_id, is_read) VALUES "
                + "(10911, 'BILL', '账单通知', '内容1', 1, 0), "
                + "(10911, 'ORDER', '工单通知', '内容2', 2, 0), "
                + "(10911, 'SYSTEM', '系统通知', '内容3', 3, 0), "
                + "(10912, 'BILL', '他人通知', '内容4', 4, 0)");

        mockMvc.perform(get("/api/notifications").header("Authorization", ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(3))
                .andExpect(jsonPath("$.data.unreadCount").value(3));

        mockMvc.perform(get("/api/notifications").param("type", "BILL").header("Authorization", ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.list[0].title").value("账单通知"));

        mockMvc.perform(get("/api/notifications").param("type", "BAD").header("Authorization", ownerToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));

        mockMvc.perform(get("/api/notifications/unread-count").header("Authorization", ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.count").value(3));

        long billNoticeId = jdbc.queryForObject(
                "select id from notification where user_id = 10911 and type = 'BILL' limit 1", Long.class);
        mockMvc.perform(post("/api/notifications/" + billNoticeId + "/read").header("Authorization", ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.read").value(true))
                .andExpect(jsonPath("$.data.unreadCount").value(2));

        // 读他人通知 → 404
        long otherNoticeId = jdbc.queryForObject(
                "select id from notification where user_id = 10912 limit 1", Long.class);
        mockMvc.perform(post("/api/notifications/" + otherNoticeId + "/read").header("Authorization", ownerToken))
                .andExpect(status().isNotFound());

        // 批量已读（按 id）
        long orderNoticeId = jdbc.queryForObject(
                "select id from notification where user_id = 10911 and type = 'ORDER' limit 1", Long.class);
        mockMvc.perform(post("/api/notifications/read-batch").header("Authorization", ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ids\":[" + orderNoticeId + "]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.updated").value(1))
                .andExpect(jsonPath("$.data.unreadCount").value(1));

        mockMvc.perform(post("/api/notifications/read-all").header("Authorization", ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.unreadCount").value(0));

        // 他人未读不受影响
        mockMvc.perform(get("/api/notifications/unread-count").header("Authorization", otherToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.count").value(1));
    }

    @Test
    @DisplayName("默认关闭真实发送：app.sms.enabled=false，通知写入后短信记录为 SKIPPED")
    void smsDisabledByDefault() {
        org.assertj.core.api.Assertions.assertThat(smsEnabled).isFalse();
        notificationService.send(10912L, NotificationType.SYSTEM, "通道关闭测试", "内容", null);
        java.util.Map<String, Object> rec = jdbc.queryForMap(
                "select status, attempts, last_error from notification_send_record where user_id = 10912 order by id desc limit 1");
        org.assertj.core.api.Assertions.assertThat(rec.get("status")).isEqualTo("SKIPPED");
        org.assertj.core.api.Assertions.assertThat(String.valueOf(rec.get("last_error"))).contains("未开启");
    }
}

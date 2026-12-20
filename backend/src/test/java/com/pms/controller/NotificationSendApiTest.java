package com.pms.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.pms.service.NotificationService;
import com.pms.service.NotificationType;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Transactional;

/** 统一通知服务集成：notification 表 + 外部通道发送记录、批量、截断。 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@TestPropertySource(properties = "app.upload-dir=target/test-uploads")
class NotificationSendApiTest {

    private static final long USER_A = 12311L;
    private static final long USER_B = 12312L;

    @Autowired private NotificationService notificationService;
    @Autowired private JdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        jdbc.update("INSERT IGNORE INTO sys_user (id, phone, password, real_name, user_type, status, created_at) VALUES "
                + "(?, '13900012311', 'x', '通知测试甲', 'RESIDENT', 'ACTIVE', NOW()), "
                + "(?, '13900012312', 'x', '通知测试乙', 'RESIDENT', 'ACTIVE', NOW())", USER_A, USER_B);
    }

    @Test
    @DisplayName("send：写 notification 表（类型枚举/截断）并生成外部通道发送记录")
    void sendWritesNotificationAndExternalRecord() {
        String title = "标".repeat(120);
        String content = "内".repeat(600);
        notificationService.send(USER_A, NotificationType.ORDER, title, content, 77L);

        Map<String, Object> row = jdbc.queryForMap(
                "select id, user_id, type, title, content, biz_id, cast(is_read as signed) as is_read from notification "
                        + "where user_id = ? order by id desc limit 1", USER_A);
        assertThat(row.get("type")).isEqualTo("ORDER");
        assertThat(String.valueOf(row.get("title"))).hasSize(100);
        assertThat(String.valueOf(row.get("content"))).hasSize(500);
        assertThat(((Number) row.get("biz_id")).longValue()).isEqualTo(77L);
        assertThat(((Number) row.get("is_read")).intValue()).isZero();

        Map<String, Object> rec = jdbc.queryForMap(
                "select notification_id, channel, phone, template_code, status from notification_send_record "
                        + "where notification_id = ? order by id desc limit 1", ((Number) row.get("id")).longValue());
        assertThat(((Number) rec.get("notification_id")).longValue()).isEqualTo(((Number) row.get("id")).longValue());
        assertThat(rec.get("channel")).isEqualTo("SMS");
        assertThat(rec.get("phone")).isEqualTo("13900012311");
        assertThat(rec.get("template_code")).isEqualTo("ORDER");
        // 测试环境默认 NoopSmsSender：记录 SKIPPED，不影响站内通知
        assertThat(rec.get("status")).isEqualTo("SKIPPED");
    }

    @Test
    @DisplayName("sendBatch：去重后逐用户写入并生成发送记录")
    void sendBatchWritesForEachDistinctUser() {
        int ok = notificationService.sendBatch(List.of(USER_A, USER_B, USER_A), NotificationType.BILL,
                "新账单已出账", "请及时缴纳", 5L);
        assertThat(ok).isEqualTo(2);

        Integer notifications = jdbc.queryForObject(
                "select count(*) from notification where user_id in (?, ?) and type = 'BILL' and biz_id = 5",
                Integer.class, USER_A, USER_B);
        assertThat(notifications).isEqualTo(2);
        Integer sendRecords = jdbc.queryForObject(
                "select count(*) from notification_send_record where user_id in (?, ?) and template_code = 'BILL'",
                Integer.class, USER_A, USER_B);
        assertThat(sendRecords).isEqualTo(2);
    }

    @Test
    @DisplayName("通知类型统一枚举：按枚举过滤查询正常，非法类型被拒绝")
    void pageFilterUsesEnumCodes() {
        notificationService.sendBatch(List.of(USER_A, USER_B), NotificationType.NOTICE, "停水公告", "明早停水", null);
        Map<String, Object> page = notificationService.page(USER_A, NotificationType.NOTICE.code(), false, 1, 10);
        assertThat(((Number) page.get("total")).intValue()).isGreaterThanOrEqualTo(1);
        assertThat(page.containsKey("unreadCount")).isTrue();
        org.assertj.core.api.Assertions.assertThatThrownBy(
                        () -> notificationService.page(USER_A, "BAD_TYPE", false, 1, 10))
                .hasMessageContaining("通知类型不合法");
    }
}

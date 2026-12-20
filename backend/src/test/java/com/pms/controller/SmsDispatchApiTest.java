package com.pms.controller;

import com.pms.service.NotificationType;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.pms.security.JwtTokenProvider;
import com.pms.security.UserPrincipal;
import com.pms.service.NotificationService;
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

/** 短信通道（开启日志实现）：模板渲染、发送记录、失败重试（定时/手动）、模板配置、权限。 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@TestPropertySource(properties = {"app.upload-dir=target/test-uploads", "app.sms.enabled=true"})
class SmsDispatchApiTest {

    private static final long USER = 11111L;
    private static final long OTHER = 11112L;
    private static final long ADMIN = 11106L;

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenProvider tokenProvider;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private NotificationService notificationService;

    private String adminToken;
    private String residentToken;

    @BeforeEach
    void setUp() {
        jdbc.update("INSERT IGNORE INTO permissions (code, module, action, description) VALUES "
                + "('notification:read','notification','read','查看消息'),('notification:manage','notification','manage','配置通道')");
        jdbc.update("INSERT IGNORE INTO role_permissions (role, permission_code) VALUES "
                + "('RESIDENT','notification:read'),('ADMIN','notification:read'),('ADMIN','notification:manage'),"
                + "('STAFF','notification:read'),('STAFF','notification:manage')");
        jdbc.update("INSERT IGNORE INTO sys_user (id, phone, password, real_name, user_type, status, created_at) VALUES "
                + "(11111, '13900011111', 'x', '短信测试住户', 'RESIDENT', 'ACTIVE', NOW()), "
                + "(11112, '13900011112', 'x', '短信测试住户2', 'RESIDENT', 'ACTIVE', NOW())");
        jdbc.update("INSERT IGNORE INTO sys_user (id, phone, password, real_name, user_type, status, created_at) "
                + "VALUES (?, '13900011106', 'x', '短信测试超管', 'ADMIN', 'ACTIVE', NOW())", ADMIN);
        adminToken = "Bearer " + tokenProvider.createToken(new UserPrincipal(ADMIN, "13900011106", "ADMIN", null));
        residentToken = "Bearer " + tokenProvider.createToken(new UserPrincipal(USER, "13900011111", "RESIDENT", null));
    }

    private Map<String, Object> latestSendRecord(long userId) {
        return jdbc.queryForMap(
                "select * from notification_send_record where user_id = ? order by id desc limit 1", userId);
    }

    @Test
    @DisplayName("通知触发短信：日志实现发送成功，模板渲染、手机号、关联通知")
    void notifySendsSms() {
        notificationService.send(USER, NotificationType.BILL, "新账单已出账", "账期 2033-01 应缴 ¥100", 88L);

        Map<String, Object> rec = latestSendRecord(USER);
        assertThat(rec.get("status")).isEqualTo("SUCCESS");
        assertThat(rec.get("attempts")).isEqualTo(1);
        assertThat(rec.get("phone")).isEqualTo("13900011111");
        assertThat(rec.get("template_code")).isEqualTo("BILL");
        assertThat(String.valueOf(rec.get("content"))).isEqualTo("【物业】账单提醒：新账单已出账。账期 2033-01 应缴 ¥100");
        assertThat(rec.get("sent_at")).isNotNull();
        assertThat(rec.get("notification_id")).isNotNull();
    }

    @Test
    @DisplayName("模板配置：管理端修改模板后，后续短信按新模板渲染；住户无权限")
    void templateUpdateUsed() throws Exception {
        mockMvc.perform(get("/api/admin/sms/templates").header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].code").isNotEmpty());

        mockMvc.perform(put("/api/admin/sms/templates/BILL").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"contentTemplate\":\"新模板:{title}|{content}\",\"enabled\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content_template").value("新模板:{title}|{content}"));

        notificationService.send(USER, NotificationType.BILL, "标题A", "内容B", null);
        Map<String, Object> rec = latestSendRecord(USER);
        assertThat(String.valueOf(rec.get("content"))).isEqualTo("新模板:标题A|内容B");

        mockMvc.perform(get("/api/admin/sms/records").header("Authorization", residentToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));

        mockMvc.perform(put("/api/admin/sms/templates/NOT_EXIST").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"contentTemplate\":\"x\"}"))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("失败重试：未达最大次数的 FAILED 记录重发成功；达到最大次数的保持 FAILED")
    void retryFailed() throws Exception {
        jdbc.update("INSERT INTO notification_send_record (user_id, channel, phone, template_code, content, status, "
                + "attempts, last_error, next_retry_at) VALUES "
                + "(11111, 'SMS', '13900011111', 'BILL', '【物业】待重试内容', 'FAILED', 1, '模拟失败', "
                + "date_sub(now(), interval 1 minute))");
        long retryable = jdbc.queryForObject("select max(id) from notification_send_record", Long.class);
        jdbc.update("INSERT INTO notification_send_record (user_id, channel, phone, template_code, content, status, "
                + "attempts, last_error, next_retry_at) VALUES "
                + "(11112, 'SMS', '13900011112', 'BILL', '【物业】已到最大次数', 'FAILED', 3, '模拟失败', "
                + "date_sub(now(), interval 1 minute))");
        long exhausted = jdbc.queryForObject("select max(id) from notification_send_record", Long.class);

        mockMvc.perform(post("/api/admin/sms/retry").header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.scanned").value(1))
                .andExpect(jsonPath("$.data.success").value(1));

        Map<String, Object> ok = jdbc.queryForMap(
                "select status, attempts, sent_at, next_retry_at from notification_send_record where id = ?", retryable);
        assertThat(ok.get("status")).isEqualTo("SUCCESS");
        assertThat(ok.get("attempts")).isEqualTo(2);
        assertThat(ok.get("sent_at")).isNotNull();
        Map<String, Object> still = jdbc.queryForMap(
                "select status, attempts from notification_send_record where id = ?", exhausted);
        assertThat(still.get("status")).isEqualTo("FAILED");
        assertThat(still.get("attempts")).isEqualTo(3);
    }

    @Test
    @DisplayName("发送记录查询：按状态筛选、包含最近错误与次数字段")
    void recordsQuery() throws Exception {
        notificationService.send(USER, NotificationType.ORDER, "工单已派单", "请保持电话畅通", 5L);

        mockMvc.perform(get("/api/admin/sms/records").param("status", "SUCCESS").param("userId", String.valueOf(USER))
                        .header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.list[0].template_code").value("ORDER"))
                .andExpect(jsonPath("$.data.list[0].attempts").value(1));
    }
}

package com.pms.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.pms.security.JwtTokenProvider;
import com.pms.security.UserPrincipal;
import com.pms.service.ConfigService;
import java.time.Duration;
import java.time.LocalDateTime;
import org.junit.jupiter.api.AfterEach;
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

/** 配置分组展示、继续迁移的硬编码常量默认值/即时生效、分组更新与加密。 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@TestPropertySource(properties = "app.upload-dir=target/test-uploads")
class ConfigGroupAndMigrationApiTest {

    private static final long ADMIN = 12606L;
    private static final long PROJECT = 12601L;
    private static final long HOUSE = 12601L;

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenProvider tokenProvider;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ConfigService configService;

    private String adminToken;

    @BeforeEach
    void setUp() {
        jdbc.update("INSERT IGNORE INTO permissions (code, module, action, description) VALUES "
                + "('config:read','config','read','查看配置'),('config:manage','config','manage','修改配置'),"
                + "('key:manage','key','manage','钥匙管理'),('key:read','key','read','查看钥匙')");
        jdbc.update("INSERT IGNORE INTO role_permissions (role, permission_code) VALUES "
                + "('ADMIN','config:read'),('ADMIN','config:manage'),('ADMIN','key:manage'),('ADMIN','key:read')");
        jdbc.update("INSERT IGNORE INTO project (id, name, address, area, building_count, status) VALUES "
                + "(12601,'配置测试小区','配置路',1000,1,'ENABLED')");
        jdbc.update("INSERT IGNORE INTO house (id, project_id, building_no, unit_no, room_no, area, status) "
                + "VALUES (12601, 12601, '配栋', '1', '101', 90, 'OCCUPIED')");
        adminToken = "Bearer " + tokenProvider.createToken(new UserPrincipal(ADMIN, "13900012606", "ADMIN", null));
    }

    @AfterEach
    void restoreConfig() {
        jdbc.update("UPDATE sys_config SET config_value = '3' WHERE config_key = 'key.borrow-default-days'");
        jdbc.update("UPDATE sys_config SET config_value = '60' WHERE config_key = 'visitor.slot-minutes'");
        configService.reloadAll();
    }

    @Test
    @DisplayName("配置清单按分组返回：登录与安全/支付/访客管理/上传与附件/租赁合同/钥匙管理/工单/通知")
    void groupsAndNewDefaults() throws Exception {
        mockMvc.perform(get("/api/admin/configs").header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[?(@.configKey == 'security.login.max-failures')].configGroup")
                        .value(org.hamcrest.Matchers.hasItem("登录与安全")))
                .andExpect(jsonPath("$.data[?(@.configKey == 'payment.expire-hours')].configGroup")
                        .value(org.hamcrest.Matchers.hasItem("支付")))
                .andExpect(jsonPath("$.data[?(@.configKey == 'upload.max-size-bytes')].configGroup")
                        .value(org.hamcrest.Matchers.hasItem("上传与附件")))
                .andExpect(jsonPath("$.data[?(@.configKey == 'attachment.orphan-hours')].configGroup")
                        .value(org.hamcrest.Matchers.hasItem("上传与附件")))
                .andExpect(jsonPath("$.data[?(@.configKey == 'lease.expiry-remind-days')].configGroup")
                        .value(org.hamcrest.Matchers.hasItem("租赁合同")))
                .andExpect(jsonPath("$.data[?(@.configKey == 'visitor.slot-minutes')].configGroup")
                        .value(org.hamcrest.Matchers.hasItem("访客管理")))
                .andExpect(jsonPath("$.data[?(@.configKey == 'key.borrow-default-days')].configGroup")
                        .value(org.hamcrest.Matchers.hasItem("钥匙管理")))
                .andExpect(jsonPath("$.data[?(@.configKey == 'order.list-max-scan')].configGroup")
                        .value(org.hamcrest.Matchers.hasItem("工单")))
                .andExpect(jsonPath("$.data[?(@.configKey == 'notification.title-max-length')].configGroup")
                        .value(org.hamcrest.Matchers.hasItem("通知")));

        // 新迁移常量的默认值（读取工具兜底一致）
        assertThat(configService.getInt("key.borrow-default-days", -1)).isEqualTo(3);
        assertThat(configService.getInt("visitor.slot-minutes", -1)).isEqualTo(60);
        assertThat(configService.getInt("order.list-max-scan", -1)).isEqualTo(1000);
        assertThat(configService.getInt("notification.title-max-length", -1)).isEqualTo(100);
        assertThat(configService.getInt("notification.content-max-length", -1)).isEqualTo(500);
        assertThat(configService.getInt("attachment.orphan-hours", -1)).isEqualTo(24);
        assertThat(configService.getInt("attachment.purge-days", -1)).isEqualTo(7);
    }

    @Test
    @DisplayName("修改分组/值即时生效并写审计；加密项分组保留、掩码回显")
    void updateGroupImmediateAndEncrypted() throws Exception {
        mockMvc.perform(put("/api/admin/configs/key.borrow-default-days").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"configValue\":\"7\",\"configGroup\":\"钥匙管理\",\"description\":\"钥匙借出默认天数\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.configValue").value("7"))
                .andExpect(jsonPath("$.data.configGroup").value("钥匙管理"));
        assertThat(configService.getInt("key.borrow-default-days", 3)).isEqualTo(7);

        String audit = jdbc.queryForObject(
                "SELECT detail_json FROM audit_logs WHERE action = 'CONFIG_UPDATE' AND target = ? ORDER BY id DESC LIMIT 1",
                String.class, "sys_config:key.borrow-default-days");
        assertThat(audit).contains("configGroup=钥匙管理").contains("success: true").contains("durationMs:");

        // 创建加密配置并指定分组；分组持久化、值掩码、库中为密文
        mockMvc.perform(post("/api/admin/configs").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"configKey\":\"config.group.secret\",\"configValue\":\"s3cr3t-value\","
                                + "\"description\":\"分组加密测试\",\"encrypted\":true,\"configGroup\":\"高级设置\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.configValue").value("******"))
                .andExpect(jsonPath("$.data.configGroup").value("高级设置"));
        String stored = jdbc.queryForObject(
                "SELECT config_value FROM sys_config WHERE config_key = 'config.group.secret'", String.class);
        assertThat(stored).startsWith("ENC:").doesNotContain("s3cr3t-value");
        assertThat(configService.get("config.group.secret", null)).isEqualTo("s3cr3t-value");

        // 编辑只改说明（不传分组/值）：分组与密文保持
        mockMvc.perform(put("/api/admin/configs/config.group.secret").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"description\":\"仅改说明\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.configGroup").value("高级设置"))
                .andExpect(jsonPath("$.data.configValue").value("******"));
        assertThat(configService.get("config.group.secret", null)).isEqualTo("s3cr3t-value");
    }

    @Test
    @DisplayName("常量即时生效：修改 key.borrow-default-days=7 后借钥匙默认归还日期为 7 天后")
    void keyBorrowUsesConfigDays() throws Exception {
        mockMvc.perform(put("/api/admin/configs/key.borrow-default-days").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"configValue\":\"7\",\"configGroup\":\"钥匙管理\"}"))
                .andExpect(status().isOk());

        jdbc.update("INSERT INTO key_record (id, project_id, house_id, key_type, quantity, available_quantity, status) "
                + "VALUES (12601, 12601, 12601, 'DOOR', 2, 2, 'IN_STOCK')");
        mockMvc.perform(post("/api/admin/keys/records/12601/borrow").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"borrower\":\"借钥匙测试\",\"quantity\":1}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("LENT"));

        LocalDateTime due = jdbc.queryForObject("SELECT due_at FROM key_record WHERE id = 12601", LocalDateTime.class);
        Duration d = Duration.between(LocalDateTime.now(), due);
        assertThat(d.toHours()).isBetween(6L * 24, 8L * 24);
    }
}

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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/** sys_config：默认值加载/兜底、修改即时生效、加密存储、审计、管理端权限；登录锁定参数生效。 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@TestPropertySource(properties = "app.upload-dir=target/test-uploads")
class ConfigApiTest {

    private static final long ADMIN = 11606L;
    private static final long STAFF = 11605L;
    private static final long RESIDENT = 11607L;
    private static final long LOGIN_USER = 11611L;

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenProvider tokenProvider;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ConfigService configService;
    @Autowired private PasswordEncoder passwordEncoder;

    private String adminToken;
    private String staffToken;
    private String residentToken;

    @BeforeEach
    void setUp() {
        jdbc.update("INSERT IGNORE INTO permissions (code, module, action, description) VALUES "
                + "('config:read','config','read','查看配置'),('config:manage','config','manage','修改配置')");
        jdbc.update("INSERT IGNORE INTO role_permissions (role, permission_code) VALUES "
                + "('ADMIN','config:read'),('ADMIN','config:manage')");
        jdbc.update("INSERT IGNORE INTO sys_user (id, phone, password, real_name, user_type, staff_role, status, created_at) "
                + "VALUES (?, '13900011606', 'x', '配置测试超管', 'ADMIN', NULL, 'ACTIVE', NOW()), "
                + "(?, '13900011605', 'x', '配置测试员工', 'STAFF', 'MANAGER', 'ACTIVE', NOW()), "
                + "(?, '13900011607', 'x', '配置测试住户', 'RESIDENT', NULL, 'ACTIVE', NOW())", ADMIN, STAFF, RESIDENT);
        adminToken = bearer(ADMIN, "ADMIN", null);
        staffToken = bearer(STAFF, "STAFF", "MANAGER");
        residentToken = bearer(RESIDENT, "RESIDENT", null);
    }

    /** 配置缓存不随测试事务回滚，显式恢复默认值避免影响后续测试。 */
    @AfterEach
    void restoreConfigCache() {
        jdbc.update("update sys_config set config_value = '5' where config_key = 'security.login.max-failures'");
        configService.reloadAll();
    }

    private String bearer(long id, String role, String staffRole) {
        return "Bearer " + tokenProvider.createToken(new UserPrincipal(id, "1390000" + id, role, staffRole));
    }

    @Test
    @DisplayName("启动加载：默认配置可读；缺失键走默认值兜底")
    void defaultsLoaded() throws Exception {
        assertThat(configService.getInt("security.login.max-failures", 99)).isEqualTo(5);
        assertThat(configService.getInt("security.login.lock-minutes", 99)).isEqualTo(10);
        assertThat(configService.getLong("payment.expire-hours", 99L)).isEqualTo(48L);
        assertThat(configService.getInt("visitor.expire-hours", 99)).isEqualTo(2);
        assertThat(configService.getLong("upload.max-size-bytes", 99L)).isEqualTo(2097152L);
        assertThat(configService.getInt("not.exist.key", 77)).isEqualTo(77);

        mockMvc.perform(get("/api/admin/configs").header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[?(@.configKey == 'security.login.max-failures')].configValue")
                        .value(org.hamcrest.Matchers.hasItem("5")))
                .andExpect(jsonPath("$.data[?(@.configKey == 'security.login.max-failures')].description")
                        .value(org.hamcrest.Matchers.hasItem(org.hamcrest.Matchers.containsString("登录"))));
    }

    @Test
    @DisplayName("修改即时生效并写审计")
    void updateImmediateAndAudit() throws Exception {
        mockMvc.perform(put("/api/admin/configs/security.login.max-failures").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"configValue\":\"2\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.configValue").value("2"));
        assertThat(configService.getInt("security.login.max-failures", 5)).isEqualTo(2);

        Integer audits = jdbc.queryForObject(
                "select count(*) from audit_logs where action = 'CONFIG_UPDATE' and target = ? and actor_id = ?",
                Integer.class, "sys_config:security.login.max-failures", ADMIN);
        assertThat(audits).isEqualTo(1);
        String detail = jdbc.queryForObject(
                "select detail_json from audit_logs where action = 'CONFIG_UPDATE' order by id desc limit 1", String.class);
        assertThat(detail).contains("params: key=security.login.max-failures").contains("success: true")
                .contains("configValue=***");

        // 不传值 = 保持不变
        mockMvc.perform(put("/api/admin/configs/security.login.max-failures").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"description\":\"新说明\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.configValue").value("2"))
                .andExpect(jsonPath("$.data.description").value("新说明"));
        assertThat(configService.getInt("security.login.max-failures", 5)).isEqualTo(2);

        mockMvc.perform(put("/api/admin/configs/not.exist").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"configValue\":\"1\"}"))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("敏感配置加密存储：库中是密文、接口回显掩码、读取得到明文；审计不含明文")
    void encryptedConfig() throws Exception {
        mockMvc.perform(post("/api/admin/configs").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"configKey\":\"test.secret\",\"configValue\":\"topsecret\","
                                + "\"description\":\"测试密钥\",\"encrypted\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.configValue").value("******"))
                .andExpect(jsonPath("$.data.encrypted").value(true));

        String stored = jdbc.queryForObject(
                "select config_value from sys_config where config_key = 'test.secret'", String.class);
        assertThat(stored).startsWith("ENC:").doesNotContain("topsecret");
        assertThat(configService.get("test.secret", null)).isEqualTo("topsecret");

        // 列表回显掩码
        mockMvc.perform(get("/api/admin/configs").header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[?(@.configKey == 'test.secret')].configValue")
                        .value(org.hamcrest.Matchers.hasItem("******")));

        // 不传值：保留原密文对应的明文
        mockMvc.perform(put("/api/admin/configs/test.secret").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"description\":\"改说明\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.configValue").value("******"));
        assertThat(configService.get("test.secret", null)).isEqualTo("topsecret");

        // 传新值：重新加密
        mockMvc.perform(put("/api/admin/configs/test.secret").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"configValue\":\"newsecret\"}"))
                .andExpect(status().isOk());
        String stored2 = jdbc.queryForObject(
                "select config_value from sys_config where config_key = 'test.secret'", String.class);
        assertThat(stored2).startsWith("ENC:").doesNotContain("newsecret");
        assertThat(configService.get("test.secret", null)).isEqualTo("newsecret");

        // 审计不含明文
        String audit = jdbc.queryForObject(
                "select detail_json from audit_logs where action = 'CONFIG_UPDATE' and target = 'sys_config:test.secret' "
                        + "order by id desc limit 1", String.class);
        assertThat(audit).doesNotContain("newsecret").doesNotContain("topsecret");
    }

    @Test
    @DisplayName("防刷参数即时生效：把失败上限改成 2 后，连续失败 2 次即锁定（正确密码也被拒）")
    void loginLockConfigTakesEffect() throws Exception {
        jdbc.update("INSERT INTO sys_user (id, phone, password, real_name, user_type, status, failed_attempts, created_at) "
                + "VALUES (?, '13900011611', ?, '锁定测试住户', 'RESIDENT', 'ACTIVE', 0, NOW())",
                LOGIN_USER, passwordEncoder.encode("abc12345"));

        mockMvc.perform(put("/api/admin/configs/security.login.max-failures").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"configValue\":\"2\"}"))
                .andExpect(status().isOk());

        String wrong = "{\"phone\":\"13900011611\",\"password\":\"wrong-pass\"}";
        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(wrong))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(wrong))
                .andExpect(status().isUnauthorized());

        // 已达上限 2：正确密码也提示锁定
        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"13900011611\",\"password\":\"abc12345\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("锁定")));
    }

    @Test
    @DisplayName("管理端权限：仅 ADMIN 可看/改（STAFF、住户 403）；新增键格式校验/重复 40902")
    void permissionsAndValidation() throws Exception {
        mockMvc.perform(get("/api/admin/configs").header("Authorization", staffToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/configs").header("Authorization", residentToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));

        mockMvc.perform(post("/api/admin/configs").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"configKey\":\"1bad\",\"configValue\":\"x\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/admin/configs").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"configKey\":\"payment.expire-hours\",\"configValue\":\"24\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40902));
    }
}

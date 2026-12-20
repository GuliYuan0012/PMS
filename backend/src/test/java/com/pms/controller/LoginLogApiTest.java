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
import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.List;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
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
import org.springframework.test.web.servlet.MvcResult;

/** 登录日志：成功/失败/锁定埋点、不记密码、XFF 防伪造、查询/导出与权限。 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = "app.upload-dir=target/test-uploads")
class LoginLogApiTest {

    private static final long ADMIN = 11706L;
    private static final long STAFF = 11705L;
    private static final long RESIDENT = 11711L;
    private String phone;
    private static final String PASSWORD = "abc12345";

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenProvider tokenProvider;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private ConfigService configService;

    private String adminToken;
    private String staffToken;
    private String residentToken;

    @BeforeEach
    void setUp() {
        jdbc.update("INSERT IGNORE INTO permissions (code, module, action, description) VALUES "
                + "('loginlog:read','loginlog','read','查看登录日志'),('loginlog:export','loginlog','export','导出登录日志'),"
                + "('config:manage','config','manage','修改配置')");
        jdbc.update("INSERT IGNORE INTO role_permissions (role, permission_code) VALUES "
                + "('ADMIN','loginlog:read'),('ADMIN','loginlog:export'),('ADMIN','config:manage')");
        jdbc.update("INSERT IGNORE INTO sys_user (id, phone, password, real_name, user_type, staff_role, status, created_at) "
                + "VALUES (?, '13900011706', 'x', '登录日志超管', 'ADMIN', NULL, 'ACTIVE', NOW()), "
                + "(?, '13900011705', 'x', '登录日志员工', 'STAFF', 'MANAGER', 'ACTIVE', NOW())", ADMIN, STAFF);
        // 每次运行用唯一手机号，避免 REQUIRES_NEW 登录日志跨运行累积影响断言
        phone = "139" + String.format("%08d", System.nanoTime() % 100000000);
        jdbc.update("INSERT INTO sys_user (id, phone, password, real_name, user_type, status, failed_attempts, created_at) "
                + "VALUES (?, ?, ?, '登录日志住户', 'RESIDENT', 'ACTIVE', 0, NOW())",
                RESIDENT, phone, passwordEncoder.encode(PASSWORD));
        adminToken = bearer(ADMIN, "ADMIN", null);
        staffToken = bearer(STAFF, "STAFF", "MANAGER");
        residentToken = bearer(RESIDENT, "RESIDENT", null);
    }

    @AfterEach
    void restoreConfig() {
        // 测试无外层事务：登录日志用 REQUIRES_NEW 提交，需显式清理本次数据
        jdbc.update("delete from login_log where phone = ?", phone);
        jdbc.update("delete from sys_user where id = ?", RESIDENT);
        jdbc.update("delete from audit_logs where action = 'EXPORT_LOGIN_LOGS'");
        jdbc.update("update sys_config set config_value = '5' where config_key = 'security.login.max-failures'");
        configService.reloadAll();
    }

    private String bearer(long id, String role, String staffRole) {
        return "Bearer " + tokenProvider.createToken(new UserPrincipal(id, "1390000" + id, role, staffRole));
    }

    private void login(String phone, String password, String xff, String ua, String remoteAddr) throws Exception {
        var builder = post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"phone\":\"" + phone + "\",\"password\":\"" + password + "\"}");
        if (xff != null) {
            builder = builder.header("X-Forwarded-For", xff);
        }
        if (ua != null) {
            builder = builder.header("User-Agent", ua);
        }
        if (remoteAddr != null) {
            builder = builder.with(req -> {
                req.setRemoteAddr(remoteAddr);
                return req;
            });
        }
        mockMvc.perform(builder);
    }

    private java.util.Map<String, Object> latestLog(String phone) {
        return jdbc.queryForMap(
                "select * from login_log where phone = ? order by id desc limit 1", phone);
    }

    @Test
    @DisplayName("成功/失败记录：手机号、IP（可信代理 XFF）、UA、结果；表结构无密码列")
    void successAndFailRecorded() throws Exception {
        login(phone, PASSWORD, "203.0.113.9", "JUnit-Agent/1.0", null);
        java.util.Map<String, Object> ok = latestLog(phone);
        assertThat(ok.get("result")).isEqualTo("SUCCESS");
        assertThat(ok.get("ip")).isEqualTo("203.0.113.9");
        assertThat(ok.get("user_agent")).isEqualTo("JUnit-Agent/1.0");
        assertThat(((Number) ok.get("user_id")).longValue()).isEqualTo(RESIDENT);

        login(phone, "wrong-pass", "203.0.113.10", "JUnit-Agent/2.0", null);
        java.util.Map<String, Object> fail = latestLog(phone);
        assertThat(fail.get("result")).isEqualTo("FAIL");
        assertThat(fail.get("reason")).isEqualTo("密码错误");
        assertThat(fail.get("ip")).isEqualTo("203.0.113.10");

        // 不存在的账号也记录（user_id 为空），且不泄露“账号不存在”
        login("13900019999", "whatever", "203.0.113.11", "JUnit-Agent/3.0", null);
        java.util.Map<String, Object> unknown = latestLog("13900019999");
        assertThat(unknown.get("result")).isEqualTo("FAIL");
        assertThat(unknown.get("user_id")).isNull();

        Integer pwdCols = jdbc.queryForObject(
                "select count(*) from information_schema.columns where table_schema = database() "
                        + "and table_name = 'login_log' and column_name like '%password%'", Integer.class);
        assertThat(pwdCols).isZero();
    }

    @Test
    @DisplayName("XFF 防伪造：仅可信代理（127.0.0.1）的 XFF 生效；不可信来源忽略 XFF；非法 IP 回退 remoteAddr")
    void spoofedXffProtection() throws Exception {
        // 不可信来源 10.0.0.5 伪造 XFF → 记录真实 remoteAddr
        login(phone, PASSWORD, "1.2.3.4", "UA-untrusted", "10.0.0.5");
        assertThat(latestLog(phone).get("ip")).isEqualTo("10.0.0.5");

        // 可信代理但 XFF 非法 → 回退 remoteAddr
        login(phone, PASSWORD, "evil, 1.2.3.4", "UA-badxff", null);
        assertThat(latestLog(phone).get("ip")).isEqualTo("127.0.0.1");

        // 可信代理给出合法 IPv6 → 采用
        login(phone, PASSWORD, "2001:db8::1", "UA-v6", null);
        assertThat(latestLog(phone).get("ip")).isEqualTo("2001:db8::1");
    }

    @Test
    @DisplayName("锁定记录：达上限记 LOCKED，锁定期内再登录也记 LOCKED")
    void lockRecorded() throws Exception {
        mockMvc.perform(put("/api/admin/configs/security.login.max-failures").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"configValue\":\"2\"}"))
                .andExpect(status().isOk());

        login(phone, "wrong-pass", null, "UA-lock", null);
        assertThat(latestLog(phone).get("result")).isEqualTo("FAIL");
        login(phone, "wrong-pass", null, "UA-lock", null);
        assertThat(latestLog(phone).get("result")).isEqualTo("LOCKED");
        assertThat(String.valueOf(latestLog(phone).get("reason"))).contains("连续失败");

        // 锁定期内，即使密码正确也记 LOCKED
        login(phone, PASSWORD, null, "UA-lock", null);
        assertThat(latestLog(phone).get("result")).isEqualTo("LOCKED");
        assertThat(latestLog(phone).get("reason")).isEqualTo("账号锁定中");

        Integer locked = jdbc.queryForObject(
                "select count(*) from login_log where phone = ? and result = 'LOCKED'", Integer.class, phone);
        assertThat(locked).isEqualTo(2);
    }

    @Test
    @DisplayName("查询与导出：按结果/手机号筛选；导出 xlsx + 时间戳文件名 + EXPORT_LOGIN_LOGS 审计；住户 403")
    void queryAndExport() throws Exception {
        login(phone, PASSWORD, null, "UA-query", null);
        login(phone, "wrong-pass", null, "UA-query", null);

        mockMvc.perform(get("/api/admin/login-logs").param("result", "SUCCESS").param("phone", phone)
                        .header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.list[0].result").value("SUCCESS"))
                .andExpect(jsonPath("$.data.list[0].phone").value(phone.substring(0, 3) + "****" + phone.substring(7)))
                .andExpect(jsonPath("$.data.list[0].user_agent").value("UA-query"));

        mockMvc.perform(get("/api/admin/login-logs").param("result", "BAD").header("Authorization", adminToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));

        mockMvc.perform(get("/api/admin/login-logs").header("Authorization", residentToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));
        mockMvc.perform(get("/api/admin/login-logs/export").header("Authorization", staffToken))
                .andExpect(status().isForbidden());

        MvcResult r = mockMvc.perform(get("/api/admin/login-logs/export").param("phone", phone)
                        .header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(r.getResponse().getContentType()).contains("spreadsheetml.sheet");
        assertThat(r.getResponse().getHeader("Content-Disposition"))
                .matches("attachment; filename=\"login-logs_\\d{8}_\\d{6}\\.xlsx\"");
        List<List<String>> rows = new ArrayList<>();
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(r.getResponse().getContentAsByteArray()))) {
            Sheet sheet = wb.getSheetAt(0);
            for (int i = 0; i <= sheet.getLastRowNum(); i++) {
                Row row = sheet.getRow(i);
                List<String> cells = new ArrayList<>();
                for (int c = 0; c < row.getLastCellNum(); c++) {
                    cells.add(row.getCell(c) == null ? "" : row.getCell(c).getStringCellValue());
                }
                rows.add(cells);
            }
        }
        assertThat(rows.get(0)).contains("手机号", "IP", "User-Agent", "结果", "原因", "时间");
        assertThat(rows.stream().anyMatch(row -> row.contains("成功"))).isTrue();
        assertThat(rows.stream().anyMatch(row -> row.contains("失败"))).isTrue();
        assertThat(rows.stream().anyMatch(row -> row.contains(phone.substring(0, 3) + "****" + phone.substring(7)))).isTrue();
        assertThat(rows.stream().noneMatch(row -> row.contains(phone))).isTrue();

        Integer audits = jdbc.queryForObject(
                "select count(*) from audit_logs where action = 'EXPORT_LOGIN_LOGS' and actor_id = ?",
                Integer.class, ADMIN);
        assertThat(audits).isGreaterThanOrEqualTo(1);
    }
}

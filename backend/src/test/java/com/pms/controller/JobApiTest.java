package com.pms.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.pms.job.JobRunner;
import com.pms.security.JwtTokenProvider;
import com.pms.security.UserPrincipal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

/** 定时任务：注册表、统一包装器、分布式锁、手动触发权限/审计、幂等、系统身份 CRON 运行。 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@TestPropertySource(properties = "app.upload-dir=target/test-uploads")
class JobApiTest {

    private static final long PROJECT = 12101L;
    private static final long HOUSE = 12101L;
    private static final long ADMIN = 12106L;
    private static final long STAFF = 12105L;
    private static final long RESIDENT = 12111L;

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenProvider tokenProvider;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private DataSource dataSource;
    @Autowired private JobRunner jobRunner;

    private String adminToken;
    private String staffToken;
    private String residentToken;

    @BeforeEach
    void setUp() {
        jdbc.update("INSERT IGNORE INTO permissions (code, module, action, description) VALUES "
                + "('job:read','job','read','查看定时任务'),('job:trigger','job','trigger','手动触发定时任务')");
        jdbc.update("INSERT IGNORE INTO role_permissions (role, permission_code) VALUES "
                + "('ADMIN','job:read'),('ADMIN','job:trigger')");
        jdbc.update("INSERT IGNORE INTO project (id, name, address, area, building_count, status) VALUES "
                + "(12101,'任务测试小区','任务路',1000,1,'ENABLED')");
        jdbc.update("INSERT IGNORE INTO house (id, project_id, building_no, unit_no, room_no, area, status) "
                + "VALUES (12101, 12101, '任栋', '1', '101', 90, 'OCCUPIED')");
        jdbc.update("INSERT IGNORE INTO sys_user (id, phone, password, real_name, user_type, staff_role, status, created_at) VALUES "
                + "(?, '13900012106', 'x', '任务测试超管', 'ADMIN', NULL, 'ACTIVE', NOW()), "
                + "(?, '13900012105', 'x', '任务测试员工', 'STAFF', 'MANAGER', 'ACTIVE', NOW()), "
                + "(?, '13900012111', 'x', '任务测试业主', 'RESIDENT', NULL, 'ACTIVE', NOW())", ADMIN, STAFF, RESIDENT);
        jdbc.update("INSERT IGNORE INTO resident (id, house_id, user_id, role, status, start_date) "
                + "VALUES (12151, 12101, 12111, 'OWNER', 'ACTIVE', '2025-01-01')");
        adminToken = bearer(ADMIN, "ADMIN", null);
        staffToken = bearer(STAFF, "STAFF", "MANAGER");
        residentToken = bearer(RESIDENT, "RESIDENT", null);
    }

    private String bearer(long id, String role, String staffRole) {
        return "Bearer " + tokenProvider.createToken(new UserPrincipal(id, "1390000" + id, role, staffRole));
    }

    private void trigger(String jobName) throws Exception {
        mockMvc.perform(post("/api/admin/jobs/" + jobName + "/run").header("Authorization", adminToken))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("注册表：9 个任务、cron 合法、处理器齐全；仅 ADMIN 可查看/触发；未知任务 404")
    void registryAndPermissions() throws Exception {
        MvcResult r = mockMvc.perform(get("/api/admin/jobs").header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(9))
                .andExpect(jsonPath("$.data[?(@.job_name == 'payment-expire')].cron_expression")
                        .value(org.hamcrest.Matchers.hasItem("0 */10 * * * *")))
                .andExpect(jsonPath("$.data[?(@.job_name == 'visitor-expire')].handler_available")
                        .value(org.hamcrest.Matchers.hasItem(true)))
                .andReturn();
        List<Map<String, Object>> jobs = jdbc.queryForList("select cron_expression from sched_job");
        assertThat(jobs).hasSize(9);
        for (Map<String, Object> job : jobs) {
            assertThat(CronExpression.isValidExpression(String.valueOf(job.get("cron_expression")))).isTrue();
        }

        mockMvc.perform(get("/api/admin/jobs").header("Authorization", residentToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/jobs").header("Authorization", staffToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/admin/jobs/payment-expire/run").header("Authorization", residentToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));
        mockMvc.perform(post("/api/admin/jobs/not-exist/run").header("Authorization", adminToken))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("手动触发：写注册表上次结果/耗时/触发方式 + 执行记录 + JOB_TRIGGER 审计；无处理器记 FAILED")
    void manualTriggerWritesRegistryHistoryAndAudit() throws Exception {
        mockMvc.perform(post("/api/admin/jobs/key-overdue/run").header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.jobName").value("key-overdue"))
                .andExpect(jsonPath("$.data.triggerType").value("MANUAL"))
                .andExpect(jsonPath("$.data.status").value("SUCCESS"))
                .andExpect(jsonPath("$.data.durationMs").value(org.hamcrest.Matchers.greaterThanOrEqualTo(0)));

        Map<String, Object> job = jdbc.queryForMap(
                "select last_status, last_trigger, last_duration_ms, last_operator_id, last_message, last_run_at "
                        + "from sched_job where job_name = 'key-overdue'");
        assertThat(job.get("last_status")).isEqualTo("SUCCESS");
        assertThat(job.get("last_trigger")).isEqualTo("MANUAL");
        assertThat(job.get("last_run_at")).isNotNull();
        assertThat(((Number) job.get("last_operator_id")).longValue()).isEqualTo(ADMIN);
        Integer runs = jdbc.queryForObject(
                "select count(*) from sched_job_run where job_name = 'key-overdue' and trigger_type = 'MANUAL' "
                        + "and status = 'SUCCESS' and operator_id = ?", Integer.class, ADMIN);
        assertThat(runs).isEqualTo(1);
        Integer audits = jdbc.queryForObject(
                "select count(*) from audit_logs where action = 'JOB_TRIGGER' and target = 'sched_job:key-overdue' "
                        + "and actor_id = ?", Integer.class, ADMIN);
        assertThat(audits).isEqualTo(1);

        mockMvc.perform(get("/api/admin/jobs/key-overdue/runs").header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].trigger_type").value("MANUAL"))
                .andExpect(jsonPath("$.data[0].status").value("SUCCESS"));

        // 无处理器的任务：手动触发记 FAILED，不影响注册表其它任务
        jdbc.update("insert into sched_job (job_name, description, cron_expression, enabled) "
                + "values ('test-missing-handler', '无处理器测试', '0 0 1 * * ?', 0)");
        mockMvc.perform(post("/api/admin/jobs/test-missing-handler/run").header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("FAILED"))
                .andExpect(jsonPath("$.data.message").value(org.hamcrest.Matchers.containsString("未注册处理器")));
        assertThat(jdbc.queryForObject("select last_status from sched_job where job_name = 'test-missing-handler'",
                String.class)).isEqualTo("FAILED");
    }

    @Test
    @DisplayName("分布式锁：其他实例持锁时手动触发返回 SKIPPED 且不执行；释放后可正常执行")
    void lockPreventsConcurrentRun() throws Exception {
        String[] statusHolder = new String[1];
        try (Connection conn = dataSource.getConnection()) {
            int got;
            try (PreparedStatement ps = conn.prepareStatement("select get_lock(?, 0)")) {
                ps.setString(1, "pms:job:key-overdue");
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    got = rs.getInt(1);
                }
            }
            assertThat(got).isEqualTo(1);
            try {
                MvcResult r = mockMvc.perform(post("/api/admin/jobs/key-overdue/run")
                                .header("Authorization", adminToken))
                        .andExpect(status().isOk())
                        .andReturn();
                String body = r.getResponse().getContentAsString();
                statusHolder[0] = body.replaceAll(".*\"status\":\"([A-Z]+)\".*", "$1");
            } finally {
                try (PreparedStatement ps = conn.prepareStatement("select release_lock(?)")) {
                    ps.setString(1, "pms:job:key-overdue");
                    try (ResultSet rs = ps.executeQuery()) {
                        rs.next();
                    }
                }
            }
        }
        assertThat(statusHolder[0]).isEqualTo("SKIPPED");
        assertThat(jdbc.queryForObject(
                "select count(*) from sched_job_run where job_name = 'key-overdue' and status = 'SKIPPED'",
                Integer.class)).isEqualTo(1);

        trigger("key-overdue");
        assertThat(jdbc.queryForObject(
                "select last_status from sched_job where job_name = 'key-overdue'", String.class)).isEqualTo("SUCCESS");
        assertThat(jdbc.queryForObject(
                "select count(*) from sched_job_run where job_name = 'key-overdue'", Integer.class)).isEqualTo(2);
    }

    @Test
    @DisplayName("幂等：访客过期/钥匙超期提醒/合同到期重复触发不重复处理、不重复提醒")
    void idempotentReruns() throws Exception {
        // 访客：过期 1 条，重复执行只处理一次、流转日志只写一次
        jdbc.update("insert into visitor (id, house_id, visitor_name, visitor_phone, pass_code, visit_at, status, operator_id) "
                + "values (12101, 12101, '访客甲', '13800138201', 'JOBTST01', ?, 'REGISTERED', ?)",
                LocalDateTime.now().minusHours(5), RESIDENT);
        trigger("visitor-expire");
        assertThat(jdbc.queryForObject("select status from visitor where id = 12101", String.class)).isEqualTo("EXPIRED");
        trigger("visitor-expire");
        Integer flowLogs = jdbc.queryForObject(
                "select count(*) from flow_log where module_code = 'VISITOR' and biz_id = 12101 and action = 'EXPIRE'",
                Integer.class);
        assertThat(flowLogs).isEqualTo(1);

        // 钥匙：超期提醒同一天只提醒一次
        jdbc.update("insert into key_record (id, project_id, house_id, key_type, quantity, available_quantity, keeper, "
                        + "borrower, borrowed_at, due_at, status) values (12101, 12101, 12101, 'DOOR', 1, 0, '管家', "
                        + "'借用人', ?, ?, 'LENT')",
                LocalDateTime.now().minusDays(3), LocalDateTime.now().minusDays(1));
        trigger("key-overdue");
        trigger("key-overdue");
        Integer keyReminds = jdbc.queryForObject(
                "select count(*) from audit_logs where action = 'KEY_OVERDUE_REMIND' and target = 'key_record:12101'",
                Integer.class);
        assertThat(keyReminds).isEqualTo(1);

        // 合同：到期只过期一次、流转日志一次
        jdbc.update("insert into lease_contract (id, project_id, house_id, lessor_name, lessee_resident_id, start_date, "
                        + "end_date, rent_fen, deposit_fen, pay_cycle, status) values (12101, 12101, 12101, '业主甲', 12151, "
                        + "'2025-01-01', ?, 300000, 0, 'MONTHLY', 'ACTIVE')",
                java.sql.Date.valueOf(java.time.LocalDate.now().minusDays(1)));
        trigger("lease-expiry");
        trigger("lease-expiry");
        assertThat(jdbc.queryForObject("select status from lease_contract where id = 12101", String.class))
                .isEqualTo("EXPIRED");
        Integer leaseLogs = jdbc.queryForObject(
                "select count(*) from flow_log where module_code = 'LEASE_CONTRACT' and biz_id = 12101 and action = 'EXPIRE'",
                Integer.class);
        assertThat(leaseLogs).isEqualTo(1);
    }

    @Test
    @DisplayName("CRON 触发以系统身份执行（无登录上下文也可运行使用 OwnershipChecker 的任务）")
    void cronRunUsesSystemIdentity() {
        jdbc.update("insert into key_record (id, project_id, house_id, key_type, quantity, available_quantity, keeper, "
                        + "borrower, borrowed_at, due_at, status) values (12102, 12101, 12101, 'DOOR', 1, 0, '管家', "
                        + "'借用人2', ?, ?, 'LENT')",
                LocalDateTime.now().minusDays(3), LocalDateTime.now().minusDays(1));
        JobRunner.JobRunResult result = jobRunner.run("key-overdue", JobRunner.TRIGGER_CRON, null);
        assertThat(result.status()).isEqualTo("SUCCESS");
        assertThat(result.triggerType()).isEqualTo("CRON");
        assertThat(result.message()).contains("reminded=1");
        Map<String, Object> run = jdbc.queryForMap(
                "select trigger_type, operator_id, status from sched_job_run where job_name = 'key-overdue' "
                        + "order by id desc limit 1");
        assertThat(run.get("trigger_type")).isEqualTo("CRON");
        assertThat(run.get("operator_id")).isNull();
        // 系统身份（1）写提醒审计
        assertThat(jdbc.queryForObject(
                "select actor_id from audit_logs where action = 'KEY_OVERDUE_REMIND' and target = 'key_record:12102' "
                        + "order by id desc limit 1", Long.class)).isEqualTo(1L);
    }

    @Test
    @DisplayName("全部注册任务手动执行成功（包装器接入无异常）")
    void allRegisteredJobsExecute() throws Exception {
        List<String> names = jdbc.queryForList("select job_name from sched_job where job_name <> 'test-missing-handler' "
                + "order by job_name", String.class);
        for (String name : names) {
            MvcResult r = mockMvc.perform(post("/api/admin/jobs/" + name + "/run").header("Authorization", adminToken))
                    .andExpect(status().isOk())
                    .andReturn();
            String body = r.getResponse().getContentAsString();
            assertThat(body).as("job=%s body=%s", name, body).contains("\"status\":\"SUCCESS\"");
        }
        Integer failed = jdbc.queryForObject(
                "select count(*) from sched_job_run where status = 'FAILED'", Integer.class);
        assertThat(failed).isZero();
    }
}

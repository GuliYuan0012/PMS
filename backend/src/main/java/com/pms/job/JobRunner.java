package com.pms.job;

import com.pms.common.BizException;
import com.pms.common.ErrorCode;
import com.pms.security.UserPrincipal;
import com.pms.service.AuditLogService;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/**
 * 定时任务统一包装器：分布式锁 → 执行处理器（计时/异常隔离）→ 更新注册表（上次执行/结果/耗时）
 * → 写执行记录 → 手动触发写审计（JOB_TRIGGER）。
 *
 * <p>定时触发时以系统身份（userId=1，ADMIN）执行，保证使用 {@code OwnershipChecker} 的旧任务可正常运行；
 * 手动触发保留当前管理员身份。
 */
@Component
public class JobRunner {

    private static final Logger log = LoggerFactory.getLogger(JobRunner.class);

    public static final String STATUS_SUCCESS = "SUCCESS";
    public static final String STATUS_FAILED = "FAILED";
    public static final String STATUS_SKIPPED = "SKIPPED";
    public static final String TRIGGER_CRON = "CRON";
    public static final String TRIGGER_MANUAL = "MANUAL";

    private final JdbcTemplate jdbc;
    private final ScheduledJobRegistry registry;
    private final JobLockManager lockManager;
    private final AuditLogService auditLogService;

    public JobRunner(JdbcTemplate jdbc, ScheduledJobRegistry registry, JobLockManager lockManager,
                     AuditLogService auditLogService) {
        this.jdbc = jdbc;
        this.registry = registry;
        this.lockManager = lockManager;
        this.auditLogService = auditLogService;
    }

    public record JobRunResult(String jobName, String triggerType, String status, String message,
                               long durationMs, LocalDateTime startedAt) {
    }

    /** 手动触发 / 定时调度统一入口；任务内部异常被包装为 FAILED 结果（不向调度线程抛出）。 */
    public JobRunResult run(String jobName, String triggerType, Long operatorId) {
        Map<String, Object> job = registry.job(jobName);
        if (job == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "定时任务不存在：" + jobName);
        }
        String trigger = TRIGGER_MANUAL.equalsIgnoreCase(triggerType) ? TRIGGER_MANUAL : TRIGGER_CRON;
        JobLockManager.LockResult<JobRunResult> exec = lockManager.execute("pms:job:" + jobName,
                () -> doRun(jobName, trigger, operatorId));
        if (!exec.acquired()) {
            log.info("[定时任务] {} 未获取到分布式锁，跳过本次{}触发", jobName, trigger);
            return record(jobName, trigger, operatorId, LocalDateTime.now(), 0L, STATUS_SKIPPED,
                    "未获取到分布式锁（其他实例正在执行）");
        }
        return exec.result();
    }

    private JobRunResult doRun(String jobName, String trigger, Long operatorId) {
        LocalDateTime startedAt = LocalDateTime.now();
        long t0 = System.currentTimeMillis();
        Authentication previous = SecurityContextHolder.getContext().getAuthentication();
        boolean switched = false;
        JobHandler handler = registry.handler(jobName);
        String status;
        String message;
        try {
            if (TRIGGER_CRON.equals(trigger)) {
                // 定时任务：系统身份（与 VisitorService 中约定的 1 = 系统/超管一致）
                setAuth(new UserPrincipal(1L, "system", "ADMIN", null));
                switched = true;
            } else if (!(previous != null && previous.getPrincipal() instanceof UserPrincipal)) {
                // 手动触发但无登录上下文（如测试/内部调用）：按操作人构造管理员身份
                long id = operatorId == null ? 0L : operatorId;
                setAuth(new UserPrincipal(id, "manual", "ADMIN", null));
                switched = true;
            }
            if (handler == null) {
                throw new IllegalStateException("未注册处理器：" + jobName);
            }
            message = handler.execute();
            if (message == null || message.isBlank()) {
                message = "执行完成";
            }
            status = STATUS_SUCCESS;
        } catch (Exception ex) {
            status = STATUS_FAILED;
            String m = ex.getMessage();
            message = (m == null || m.isBlank()) ? ex.getClass().getSimpleName() : m;
            log.warn("[定时任务] {} 执行失败: {}", jobName, message);
        } finally {
            if (switched) {
                if (previous == null) {
                    SecurityContextHolder.clearContext();
                } else {
                    SecurityContextHolder.getContext().setAuthentication(previous);
                }
            }
        }
        long duration = Math.max(0L, System.currentTimeMillis() - t0);
        return record(jobName, trigger, operatorId, startedAt, duration, status, message);
    }

    private void setAuth(UserPrincipal principal) {
        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                principal, null, List.of(new SimpleGrantedAuthority("job:system")));
        SecurityContextHolder.getContext().setAuthentication(auth);
    }

    private JobRunResult record(String jobName, String trigger, Long operatorId, LocalDateTime startedAt,
                                long duration, String status, String message) {
        String msg = message == null ? null : (message.length() > 500 ? message.substring(0, 500) : message);
        jdbc.update("insert into sched_job_run (job_name, trigger_type, operator_id, started_at, duration_ms, "
                        + "status, message) values (?, ?, ?, ?, ?, ?, ?)",
                jobName, trigger, operatorId, startedAt, duration, status, msg);
        jdbc.update("update sched_job set last_run_at = ?, last_status = ?, last_duration_ms = ?, last_message = ?, "
                        + "last_trigger = ?, last_operator_id = ? where job_name = ?",
                startedAt, status, duration, msg, trigger, operatorId, jobName);
        if (TRIGGER_MANUAL.equals(trigger)) {
            auditLogService.record(operatorId, "JOB_TRIGGER", "sched_job:" + jobName,
                    "status=" + status + ",durationMs=" + duration + ",message=" + (msg == null ? "" : msg));
        }
        log.info("[定时任务] {} 执行{} trigger={} duration={}ms message={}", jobName, status, trigger, duration, msg);
        return new JobRunResult(jobName, trigger, status, msg, duration, startedAt);
    }
}

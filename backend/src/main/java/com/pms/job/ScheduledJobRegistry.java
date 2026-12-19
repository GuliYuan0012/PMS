package com.pms.job;

import com.pms.service.FileService;
import com.pms.service.InspectionService;
import com.pms.service.KeyService;
import com.pms.service.LeaseService;
import com.pms.service.ParkingService;
import com.pms.service.PaymentOrderService;
import com.pms.service.SellerScoreService;
import com.pms.service.VisitorService;
import com.pms.sms.SmsDispatchService;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * 定时任务注册表：处理器（代码）与调度元数据（sched_job 表：任务名、cron、上次执行/结果/耗时）一一对应。
 * 业务语义仍由各 Service 原方法承载，这里只做编排与结果汇总，不修改业务行为。
 */
@Component
public class ScheduledJobRegistry {

    private final JdbcTemplate jdbc;
    private final Map<String, JobHandler> handlers = new LinkedHashMap<>();

    public ScheduledJobRegistry(JdbcTemplate jdbc,
                                PaymentOrderService paymentOrderService,
                                SellerScoreService sellerScoreService,
                                VisitorService visitorService,
                                InspectionService inspectionService,
                                ParkingService parkingService,
                                LeaseService leaseService,
                                KeyService keyService,
                                FileService fileService,
                                SmsDispatchService smsDispatchService) {
        this.jdbc = jdbc;
        handlers.put("payment-expire", () -> "canceled=" + paymentOrderService.expireStale());
        handlers.put("seller-score-recalculate", () -> "recalculated=" + sellerScoreService.recalculateAll());
        handlers.put("visitor-expire", () -> "expired=" + visitorService.expireOverdue());
        handlers.put("inspection-generate", () -> "created=" + inspectionService.generateScheduledTasks());
        handlers.put("parking-downgrade", () -> "downgraded=" + parkingService.downgradeScheduled());
        handlers.put("lease-expiry", () -> {
            Map<String, Object> m = leaseService.expiryScheduled();
            return "expired=" + m.get("expired") + ",reminded=" + m.get("reminded");
        });
        handlers.put("key-overdue", () -> "reminded=" + keyService.overdueScheduled());
        handlers.put("attachment-cleanup", () -> {
            Map<String, Object> m = fileService.cleanup();
            return "filesDeleted=" + m.get("filesDeleted") + ",filesPurged=" + m.get("filesPurged")
                    + ",rowsPurged=" + m.get("rowsPurged");
        });
        handlers.put("sms-retry", () -> {
            Map<String, Object> m = smsDispatchService.retryFailed();
            return "scanned=" + m.get("scanned") + ",success=" + m.get("success")
                    + ",stillFailed=" + m.get("stillFailed");
        });
    }

    public JobHandler handler(String jobName) {
        return handlers.get(jobName);
    }

    public Set<String> handlerNames() {
        return handlers.keySet();
    }

    /** 注册表行 + 是否有对应处理器。 */
    public List<Map<String, Object>> listJobs() {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select job_name, description, cron_expression, enabled, last_run_at, last_status, last_duration_ms, "
                        + "last_message, last_trigger, last_operator_id, updated_at from sched_job order by job_name");
        for (Map<String, Object> row : rows) {
            row.put("handler_available", handlers.containsKey(String.valueOf(row.get("job_name"))));
        }
        return rows;
    }

    public Map<String, Object> job(String jobName) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select job_name, description, cron_expression, enabled from sched_job where job_name = ?", jobName);
        return rows.isEmpty() ? null : rows.get(0);
    }

    public List<Map<String, Object>> enabledJobs() {
        return jdbc.queryForList(
                "select job_name, cron_expression from sched_job where enabled = 1 order by job_name");
    }

    public List<Map<String, Object>> runs(String jobName, int limit) {
        int n = Math.min(Math.max(limit, 1), 100);
        return jdbc.queryForList(
                "select id, job_name, trigger_type, operator_id, started_at, duration_ms, status, message "
                        + "from sched_job_run where job_name = ? order by id desc limit ?", jobName, n);
    }
}

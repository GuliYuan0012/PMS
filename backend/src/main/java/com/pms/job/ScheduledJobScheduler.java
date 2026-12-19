package com.pms.job;

import jakarta.annotation.PreDestroy;
import java.time.ZoneId;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.scheduling.support.CronTrigger;
import org.springframework.stereotype.Component;

/**
 * 注册表驱动调度：启动后读取 sched_job 中 enabled=1 的任务，按 cron_expression 调度到统一包装器。
 * cron 固定按 app.jobs.zone（默认 Asia/Shanghai）解析，不依赖 JVM/容器默认时区。
 */
@Component
public class ScheduledJobScheduler {

    private static final Logger log = LoggerFactory.getLogger(ScheduledJobScheduler.class);

    private final ScheduledJobRegistry registry;
    private final JobRunner jobRunner;

    @Value("${app.jobs.scheduling-enabled:true}")
    private boolean schedulingEnabled;

    @Value("${app.jobs.zone:Asia/Shanghai}")
    private String zone;

    private ThreadPoolTaskScheduler scheduler;

    public ScheduledJobScheduler(ScheduledJobRegistry registry, JobRunner jobRunner) {
        this.registry = registry;
        this.jobRunner = jobRunner;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void start() {
        if (!schedulingEnabled) {
            log.info("[定时任务] 自动调度已关闭（app.jobs.scheduling-enabled=false），仅支持手动触发");
            return;
        }
        ZoneId zoneId;
        try {
            zoneId = ZoneId.of(zone);
        } catch (Exception ex) {
            log.warn("[定时任务] 时区配置非法（{}），回退到系统默认时区", zone);
            zoneId = ZoneId.systemDefault();
        }
        ThreadPoolTaskScheduler s = new ThreadPoolTaskScheduler();
        s.setPoolSize(4);
        s.setThreadNamePrefix("pms-job-");
        s.setWaitForTasksToCompleteOnShutdown(true);
        s.setAwaitTerminationSeconds(30);
        s.initialize();
        this.scheduler = s;

        for (Map<String, Object> job : registry.enabledJobs()) {
            String name = String.valueOf(job.get("job_name"));
            String cron = String.valueOf(job.get("cron_expression"));
            if (registry.handler(name) == null) {
                log.warn("[定时任务] {} 无对应处理器，跳过自动调度", name);
                continue;
            }
            try {
                CronExpression.parse(cron);
                s.schedule(() -> {
                    try {
                        jobRunner.run(name, JobRunner.TRIGGER_CRON, null);
                    } catch (Exception ex) {
                        log.warn("[定时任务] {} 调度执行异常: {}", name, ex.getMessage());
                    }
                }, new CronTrigger(cron, zoneId));
                log.info("[定时任务] 已注册 {} cron={} zone={}", name, cron, zoneId);
            } catch (Exception ex) {
                log.error("[定时任务] {} cron 非法/注册失败: cron={}, err={}", name, cron, ex.getMessage());
            }
        }
    }

    @PreDestroy
    public void stop() {
        if (scheduler != null) {
            scheduler.shutdown();
        }
    }
}

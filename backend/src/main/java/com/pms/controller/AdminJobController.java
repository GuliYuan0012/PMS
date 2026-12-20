package com.pms.controller;

import com.pms.security.DataScope;
import com.pms.common.ApiResponse;
import com.pms.job.JobRunner;
import com.pms.job.ScheduledJobRegistry;
import com.pms.security.OwnershipChecker;
import java.util.List;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 管理端定时任务：查看注册表/上次结果、执行记录、手动触发（需 job:trigger）。 */
@DataScope
@RestController
@RequestMapping("/api/admin/jobs")
public class AdminJobController {

    private final ScheduledJobRegistry registry;
    private final JobRunner jobRunner;
    private final OwnershipChecker ownershipChecker;

    public AdminJobController(ScheduledJobRegistry registry, JobRunner jobRunner,
                              OwnershipChecker ownershipChecker) {
        this.registry = registry;
        this.jobRunner = jobRunner;
        this.ownershipChecker = ownershipChecker;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('job:read')")
    public ApiResponse<List<Map<String, Object>>> list() {
        return ApiResponse.ok(registry.listJobs());
    }

    @GetMapping("/{jobName}/runs")
    @PreAuthorize("hasAuthority('job:read')")
    public ApiResponse<List<Map<String, Object>>> runs(@PathVariable String jobName,
                                                       @RequestParam(defaultValue = "20") int limit) {
        return ApiResponse.ok(registry.runs(jobName, limit));
    }

    @PostMapping("/{jobName}/run")
    @PreAuthorize("hasAuthority('job:trigger')")
    public ApiResponse<JobRunner.JobRunResult> run(@PathVariable String jobName) {
        return ApiResponse.ok(jobRunner.run(jobName, JobRunner.TRIGGER_MANUAL, ownershipChecker.currentUserId()));
    }
}

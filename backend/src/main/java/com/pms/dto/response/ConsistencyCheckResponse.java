package com.pms.dto.response;

import java.util.List;
import java.util.Map;

/** 只读数据一致性校验结果（/api/admin/consistency-check）。 */
public record ConsistencyCheckResponse(
        String checkedAt,
        int totalChecks,
        int passedChecks,
        int failedChecks,
        int totalIssues,
        List<CheckResult> checks,
        List<Issue> issues
) {
    public record CheckResult(
            String key,
            String name,
            String description,
            boolean passed,
            int issueCount,
            List<Issue> issues
    ) {
    }

    public record Issue(
            String checkKey,
            String checkName,
            String type,
            String message,
            Long bizId,
            Map<String, Object> details
    ) {
    }
}

package com.pms.controller;

import com.pms.security.DataScope;
import com.pms.common.ApiResponse;
import com.pms.security.UserPrincipal;
import com.pms.service.ReviewReportService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** 评价举报接口（最小版）。 */
@DataScope
@RestController
public class ReviewReportController {

    private final ReviewReportService reportService;

    public ReviewReportController(ReviewReportService reportService) {
        this.reportService = reportService;
    }

    public record ReportRequest(@NotBlank(message = "举报理由不能为空") @Size(max = 200) String reason) {
    }

    public record AdjudicateRequest(@NotBlank String status) {
    }

    @PostMapping("/api/reviews/{id}/reports")
    @PreAuthorize("hasAuthority('review:create')")
    public ApiResponse<Map<String, Object>> submit(@PathVariable Long id,
                                                   @Valid @RequestBody ReportRequest request,
                                                   @AuthenticationPrincipal UserPrincipal principal) {
        reportService.submit(id, principal.userId(), request.reason());
        return ApiResponse.ok(Map.of("submitted", true));
    }

    @PatchMapping("/api/admin/reports/{id}")
    @PreAuthorize("hasAuthority('review:moderate')")
    public ApiResponse<Map<String, Object>> adjudicate(@PathVariable Long id,
                                                       @Valid @RequestBody AdjudicateRequest request,
                                                       @AuthenticationPrincipal UserPrincipal principal) {
        boolean upheld = "UPHELD".equalsIgnoreCase(request.status());
        if (!upheld && !"REJECTED".equalsIgnoreCase(request.status())) {
            throw new IllegalArgumentException("status 只能是 UPHELD 或 REJECTED");
        }
        reportService.adjudicate(id, upheld, principal.userId());
        return ApiResponse.ok(Map.of("handled", true, "status", upheld ? "UPHELD" : "REJECTED"));
    }
}
package com.pms.controller;

import com.pms.common.ApiResponse;
import com.pms.common.ExcelExportUtil;
import com.pms.security.OwnershipChecker;
import com.pms.service.AuditLogService;
import com.pms.service.FinanceReportService;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 财务报表（只读聚合）：应收/实收/欠费、缴费方式分布、退款汇总、导出。 */
@RestController
@RequestMapping("/api/admin/finance")
public class FinanceReportController {

    private final FinanceReportService service;
    private final AuditLogService auditLogService;
    private final OwnershipChecker ownershipChecker;

    public FinanceReportController(FinanceReportService service, AuditLogService auditLogService,
                                   OwnershipChecker ownershipChecker) {
        this.service = service;
        this.auditLogService = auditLogService;
        this.ownershipChecker = ownershipChecker;
    }

    @GetMapping("/report")
    @PreAuthorize("hasAuthority('finance:read')")
    public ApiResponse<Map<String, Object>> report(@RequestParam(required = false) Long projectId,
                                                   @RequestParam(required = false) String startMonth,
                                                   @RequestParam(required = false) String endMonth) {
        return ApiResponse.ok(service.overview(projectId, startMonth, endMonth));
    }

    /** 导出报表（多工作表 xlsx，文件名含时间戳，写 EXPORT_FINANCE_REPORT 审计）。 */
    @GetMapping("/report/export")
    @PreAuthorize("hasAuthority('finance:export')")
    public void export(@RequestParam(required = false) Long projectId,
                       @RequestParam(required = false) String startMonth,
                       @RequestParam(required = false) String endMonth,
                       HttpServletResponse response) throws IOException {
        List<ExcelExportUtil.SheetData> sheets = service.exportSheets(projectId, startMonth, endMonth);
        int rows = ExcelExportUtil.exportSheets(response, "finance-report", sheets);
        Map<String, Object> range = Map.of();
        auditLogService.record(ownershipChecker.currentUserId(), "EXPORT_FINANCE_REPORT", "finance_report",
                "rows=" + rows + ",startMonth=" + startMonth + ",endMonth=" + endMonth + ",projectId=" + projectId);
    }
}

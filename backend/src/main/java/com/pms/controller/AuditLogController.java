package com.pms.controller;

import com.pms.common.ApiResponse;
import com.pms.common.ExcelExportUtil;
import com.pms.security.OwnershipChecker;
import com.pms.service.AuditLogService;
import com.pms.service.ExportService;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 管理端审计日志查询与导出。 */
@RestController
@RequestMapping("/api/admin/audit-logs")
public class AuditLogController {

    private final ExportService exportService;
    private final AuditLogService auditLogService;
    private final OwnershipChecker ownershipChecker;

    public AuditLogController(ExportService exportService, AuditLogService auditLogService,
                              OwnershipChecker ownershipChecker) {
        this.exportService = exportService;
        this.auditLogService = auditLogService;
        this.ownershipChecker = ownershipChecker;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('system:audit')")
    public ApiResponse<Map<String, Object>> list(@RequestParam(required = false) String action,
                                                 @RequestParam(required = false) String keyword,
                                                 @RequestParam(required = false) Long actorId,
                                                 @RequestParam(required = false) String startDate,
                                                 @RequestParam(required = false) String endDate,
                                                 @RequestParam(defaultValue = "1") int page,
                                                 @RequestParam(defaultValue = "20") int pageSize) {
        return ApiResponse.ok(exportService.auditLogPage(action, keyword, actorId, startDate, endDate, page, pageSize));
    }

    /** 审计日志导出（分批流式 xlsx，文件名含时间戳；导出动作本身也写审计）。 */
    @GetMapping("/export")
    @PreAuthorize("hasAuthority('system:audit')")
    public void export(@RequestParam(required = false) String action,
                       @RequestParam(required = false) String keyword,
                       @RequestParam(required = false) Long actorId,
                       @RequestParam(required = false) String startDate,
                       @RequestParam(required = false) String endDate,
                       HttpServletResponse response) throws IOException {
        String[] headers = {"日志ID", "操作人ID", "操作人", "动作", "目标", "详情", "时间"};
        int rows = ExcelExportUtil.export(response, "audit-logs", "审计日志", headers,
                (offset, limit) -> exportService.auditLogRows(action, keyword, actorId, startDate, endDate, offset, limit));
        auditLogService.record(ownershipChecker.currentUserId(), "EXPORT_AUDIT_LOGS", "audit_logs",
                "rows=" + rows + ",action=" + action + ",keyword=" + keyword + ",actorId=" + actorId
                        + ",start=" + startDate + ",end=" + endDate);
    }
}

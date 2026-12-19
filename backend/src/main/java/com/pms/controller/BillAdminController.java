package com.pms.controller;

import com.pms.common.ApiResponse;
import com.pms.common.ExcelExportUtil;
import com.pms.common.ErrorCode;
import com.pms.common.BizException;
import com.pms.security.OwnershipChecker;
import com.pms.service.AuditLogService;
import com.pms.service.BillAdminService;
import com.pms.service.ExportService;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.io.IOException;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 账单出账与查询（管理端）。 */
@RestController
@RequestMapping("/api/admin/bills")
public class BillAdminController {

    private final BillAdminService service;
    private final ExportService exportService;
    private final AuditLogService auditLogService;
    private final OwnershipChecker ownershipChecker;

    public BillAdminController(BillAdminService service, ExportService exportService,
                               AuditLogService auditLogService, OwnershipChecker ownershipChecker) {
        this.service = service;
        this.exportService = exportService;
        this.auditLogService = auditLogService;
        this.ownershipChecker = ownershipChecker;
    }

    public record GenerateRequest(@NotBlank String period, @NotNull Long feeItemId, Boolean useBalance) {
    }

    @PostMapping("/generate")
    @PreAuthorize("hasAuthority('bill:generate')")
    public ApiResponse<Map<String, Object>> generate(@Valid @RequestBody GenerateRequest request) {
        return ApiResponse.ok(service.generate(request.period(), request.feeItemId(),
                Boolean.TRUE.equals(request.useBalance())));
    }

    @GetMapping
    @PreAuthorize("hasAuthority('bill:read_all')")
    public ApiResponse<Map<String, Object>> list(@RequestParam(required = false) String period,
                                                 @RequestParam(required = false) String status,
                                                 @RequestParam(required = false) Long houseId,
                                                 @RequestParam(defaultValue = "1") int page,
                                                 @RequestParam(defaultValue = "20") int pageSize) {
        return ApiResponse.ok(service.list(period, status, houseId, page, pageSize));
    }

    /** 账单明细导出（分批流式 xlsx，文件名含时间戳）。 */
    @GetMapping("/export")
    @PreAuthorize("hasAuthority('bill:read_all')")
    public void export(@RequestParam(required = false) String period,
                       @RequestParam(required = false) String status,
                       @RequestParam(required = false) Long houseId,
                       HttpServletResponse response) throws IOException {
        String[] headers = {"账单ID", "房屋", "费用项", "账期", "应收(元)", "已缴(元)", "应缴日期", "状态"};
        int rows = ExcelExportUtil.export(response, "bills", "账单明细", headers,
                (offset, limit) -> exportService.billRows(period, status, houseId, offset, limit));
        auditLogService.record(ownershipChecker.currentUserId(), "EXPORT_BILLS", "bills",
                "rows=" + rows + ",period=" + period + ",status=" + status + ",houseId=" + houseId);
    }
}

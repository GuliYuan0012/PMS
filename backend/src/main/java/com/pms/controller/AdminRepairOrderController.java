package com.pms.controller;

import com.pms.common.ApiResponse;
import com.pms.common.ExcelExportUtil;
import com.pms.dto.request.RejectRequest;
import com.pms.dto.response.PageResult;
import com.pms.dto.response.RepairOrderResponse;
import com.pms.security.OwnershipChecker;
import com.pms.service.AuditLogService;
import com.pms.service.ExportService;
import com.pms.service.RepairOrderService;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.io.IOException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 物业侧工单审核接口（对应"商品审核"）。 */
@RestController
@RequestMapping("/api/admin/repair-orders")
public class AdminRepairOrderController {

    private final RepairOrderService service;
    private final ExportService exportService;
    private final AuditLogService auditLogService;
    private final OwnershipChecker ownershipChecker;

    public AdminRepairOrderController(RepairOrderService service, ExportService exportService,
                                      AuditLogService auditLogService, OwnershipChecker ownershipChecker) {
        this.service = service;
        this.exportService = exportService;
        this.auditLogService = auditLogService;
        this.ownershipChecker = ownershipChecker;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('order:pool')")
    public ApiResponse<PageResult<RepairOrderResponse>> pendingList(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String keyword) {
        return ApiResponse.ok(service.adminList(page, pageSize, status, category, keyword));
    }

    /** 工单列表导出（分批流式 xlsx，文件名含时间戳）。 */
    @GetMapping("/export")
    @PreAuthorize("hasAuthority('order:pool')")
    public void export(@RequestParam(required = false) String status,
                       @RequestParam(required = false) String category,
                       @RequestParam(required = false) String keyword,
                       HttpServletResponse response) throws IOException {
        String[] headers = {"工单ID", "房屋", "分类", "问题描述", "紧急度", "状态", "报修人", "维修工",
                "创建时间", "完成时间"};
        int rows = ExcelExportUtil.export(response, "repair-orders", "工单列表", headers,
                (offset, limit) -> exportService.repairOrderRows(status, category, keyword, offset, limit));
        auditLogService.record(ownershipChecker.currentUserId(), "EXPORT_ORDERS", "repair_order",
                "rows=" + rows + ",status=" + status + ",category=" + category + ",keyword=" + keyword);
    }

    @PostMapping("/{id}/approve")
    @PreAuthorize("hasAuthority('order:assign')")
    public ApiResponse<RepairOrderResponse> approve(@PathVariable Long id,
                                                    @RequestParam(required = false) Long assigneeId) {
        return ApiResponse.ok(service.approve(id, assigneeId));
    }

    @PostMapping("/{id}/reject")
    @PreAuthorize("hasAuthority('order:invalidate')")
    public ApiResponse<RepairOrderResponse> reject(@PathVariable Long id,
                                                   @Valid @RequestBody RejectRequest request) {
        return ApiResponse.ok(service.reject(id, request.reason()));
    }
}

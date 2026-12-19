package com.pms.controller;

import com.pms.common.ApiResponse;
import com.pms.common.ExcelExportUtil;
import com.pms.dto.request.RejectRequest;
import com.pms.dto.response.PaymentResponse;
import com.pms.security.OwnershipChecker;
import com.pms.service.AuditLogService;
import com.pms.service.ExportService;
import com.pms.service.PaymentOrderService;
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

/** 卖家（物业财务）侧订单接口。 */
@RestController
@RequestMapping("/api/admin/payments")
public class AdminPaymentController {

    private final PaymentOrderService service;
    private final ExportService exportService;
    private final AuditLogService auditLogService;
    private final OwnershipChecker ownershipChecker;

    public AdminPaymentController(PaymentOrderService service, ExportService exportService,
                                  AuditLogService auditLogService, OwnershipChecker ownershipChecker) {
        this.service = service;
        this.exportService = exportService;
        this.auditLogService = auditLogService;
        this.ownershipChecker = ownershipChecker;
    }

    @PostMapping("/{id}/confirm")
    @PreAuthorize("hasAuthority('bill:collect')")
    public ApiResponse<PaymentResponse> confirm(@PathVariable Long id) {
        return ApiResponse.ok(service.confirm(id));
    }

    @PostMapping("/{id}/reject")
    @PreAuthorize("hasAuthority('bill:collect')")
    public ApiResponse<PaymentResponse> reject(@PathVariable Long id,
                                               @Valid @RequestBody RejectRequest request) {
        return ApiResponse.ok(service.reject(id, request.reason()));
    }

    /** 缴费流水导出（分批流式 xlsx，文件名含时间戳）。 */
    @GetMapping("/export")
    @PreAuthorize("hasAuthority('bill:read_all')")
    public void export(@RequestParam(required = false) String status,
                       @RequestParam(required = false) String period,
                       @RequestParam(required = false) Long houseId,
                       HttpServletResponse response) throws IOException {
        String[] headers = {"缴费ID", "账单ID", "房屋", "付款人", "手机号", "渠道", "交易号",
                "金额(元)", "状态", "支付时间", "创建时间"};
        int rows = ExcelExportUtil.export(response, "payments", "缴费流水", headers,
                (offset, limit) -> exportService.paymentRows(status, period, houseId, offset, limit));
        auditLogService.record(ownershipChecker.currentUserId(), "EXPORT_PAYMENTS", "payments",
                "rows=" + rows + ",status=" + status + ",period=" + period + ",houseId=" + houseId);
    }
}

package com.pms.controller;

import com.pms.security.DataScope;
import com.pms.common.ApiResponse;
import com.pms.service.InvoiceService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 管理端发票：按业主/状态查询、开票、作废。 */
@DataScope
@RestController
@RequestMapping("/api/admin/invoices")
public class AdminInvoiceController {

    private final InvoiceService service;

    public AdminInvoiceController(InvoiceService service) {
        this.service = service;
    }

    public record IssueRequest(@NotBlank @Size(max = 50) String invoiceNo) {
    }

    public record CancelRequest(@Size(max = 200) String remark) {
    }

    @GetMapping
    @PreAuthorize("hasAuthority('invoice:manage')")
    public ApiResponse<Map<String, Object>> list(@RequestParam(required = false) Long projectId,
                                                 @RequestParam(required = false) Long ownerId,
                                                 @RequestParam(required = false) String status,
                                                 @RequestParam(required = false) Long paymentId,
                                                 @RequestParam(required = false) String keyword,
                                                 @RequestParam(defaultValue = "1") int page,
                                                 @RequestParam(defaultValue = "10") int pageSize) {
        return ApiResponse.ok(service.adminPage(projectId, ownerId, status, paymentId, keyword, page, pageSize));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('invoice:manage')")
    public ApiResponse<Map<String, Object>> detail(@PathVariable Long id) {
        return ApiResponse.ok(service.detail(id));
    }

    @PostMapping("/{id}/issue")
    @PreAuthorize("hasAuthority('invoice:manage')")
    public ApiResponse<Map<String, Object>> issue(@PathVariable Long id, @Valid @RequestBody IssueRequest request) {
        return ApiResponse.ok(service.issue(id, request.invoiceNo()));
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAuthority('invoice:manage')")
    public ApiResponse<Map<String, Object>> cancel(@PathVariable Long id,
                                                   @RequestBody(required = false) CancelRequest request) {
        return ApiResponse.ok(service.cancel(id, request == null ? null : request.remark()));
    }
}

package com.pms.controller;

import com.pms.security.DataScope;
import com.pms.common.ApiResponse;
import com.pms.service.InvoiceService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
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

/** 住户端发票：缴费后申请开票、查看自己的发票。 */
@DataScope
@RestController
@RequestMapping("/api/invoices")
public class InvoiceController {

    private final InvoiceService service;

    public InvoiceController(InvoiceService service) {
        this.service = service;
    }

    public record ApplyRequest(@NotNull Long paymentId,
                               @NotBlank @Size(max = 100) String title,
                               @Size(max = 30) String taxNo,
                               String invoiceType,
                               Long amountFen) {
    }

    @PostMapping
    @PreAuthorize("hasAuthority('invoice:apply')")
    public ApiResponse<Map<String, Object>> apply(@Valid @RequestBody ApplyRequest request) {
        return ApiResponse.ok(service.apply(request.paymentId(), request.title(), request.taxNo(),
                request.invoiceType(), request.amountFen()));
    }

    @GetMapping("/my")
    @PreAuthorize("hasAuthority('invoice:read')")
    public ApiResponse<Map<String, Object>> my(@RequestParam(required = false) String status,
                                               @RequestParam(defaultValue = "1") int page,
                                               @RequestParam(defaultValue = "10") int pageSize) {
        return ApiResponse.ok(service.myPage(status, page, pageSize));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('invoice:read')")
    public ApiResponse<Map<String, Object>> detail(@PathVariable Long id) {
        return ApiResponse.ok(service.detail(id));
    }
}

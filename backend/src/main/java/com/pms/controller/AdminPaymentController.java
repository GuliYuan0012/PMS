package com.pms.controller;

import com.pms.common.ApiResponse;
import com.pms.dto.request.RejectRequest;
import com.pms.dto.response.PaymentResponse;
import com.pms.service.PaymentOrderService;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 卖家（物业财务）侧订单接口。 */
@RestController
@RequestMapping("/api/admin/payments")
public class AdminPaymentController {

    private final PaymentOrderService service;

    public AdminPaymentController(PaymentOrderService service) {
        this.service = service;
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
}
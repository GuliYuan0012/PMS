package com.pms.controller;

import com.pms.security.DataScope;
import com.pms.common.ApiResponse;
import com.pms.dto.response.PageResult;
import com.pms.dto.response.PaymentResponse;
import com.pms.service.PaymentOrderService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 买家侧订单接口。 */
@DataScope
@RestController
@RequestMapping("/api")
public class PaymentOrderController {

    private final PaymentOrderService service;

    public PaymentOrderController(PaymentOrderService service) {
        this.service = service;
    }

    @PostMapping("/bills/{billId}/payments")
    @PreAuthorize("hasAuthority('bill:pay')")
    public ApiResponse<PaymentResponse> create(@PathVariable Long billId,
                                               @RequestParam(required = false) String channel) {
        return ApiResponse.ok(service.createIntent(billId, channel));
    }

    @GetMapping("/payments/my")
    @PreAuthorize("hasAuthority('bill:read') or hasAuthority('bill:read_all')")
    public ApiResponse<PageResult<PaymentResponse>> myOrders(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(defaultValue = "buyer") String role) {
        return ApiResponse.ok(service.myOrders(page, pageSize, role));
    }

    @GetMapping("/payments/{id}")
    @PreAuthorize("hasAuthority('bill:read') or hasAuthority('bill:read_all')")
    public ApiResponse<PaymentResponse> detail(@PathVariable Long id) {
        return ApiResponse.ok(service.detail(id));
    }

    @PostMapping("/payments/{id}/cancel")
    @PreAuthorize("hasAuthority('bill:pay')")
    public ApiResponse<PaymentResponse> cancel(@PathVariable Long id) {
        return ApiResponse.ok(service.cancel(id));
    }

    @PostMapping("/payments/{id}/complete")
    @PreAuthorize("hasAuthority('bill:pay')")
    public ApiResponse<PaymentResponse> complete(@PathVariable Long id) {
        return ApiResponse.ok(service.complete(id));
    }
}
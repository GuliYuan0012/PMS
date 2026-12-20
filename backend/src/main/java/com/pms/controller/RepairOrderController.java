package com.pms.controller;

import com.pms.security.DataScope;
import com.pms.common.ApiResponse;
import com.pms.dto.request.CreateRepairOrderRequest;
import com.pms.dto.request.UpdateRepairOrderRequest;
import com.pms.dto.response.PageResult;
import com.pms.dto.response.RepairOrderResponse;
import com.pms.service.RepairOrderService;
import java.util.List;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 住户侧工单接口（对应"商品"）。 */
@DataScope
@RestController
@RequestMapping("/api/repair-orders")
public class RepairOrderController {

    private final RepairOrderService service;

    public RepairOrderController(RepairOrderService service) {
        this.service = service;
    }

    @PostMapping
    @PreAuthorize("hasAuthority('order:submit')")
    public ApiResponse<RepairOrderResponse> create(@Valid @RequestBody CreateRepairOrderRequest request) {
        return ApiResponse.ok(service.create(request));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('order:submit')")
    public ApiResponse<RepairOrderResponse> update(@PathVariable Long id,
                                                   @Valid @RequestBody UpdateRepairOrderRequest request) {
        return ApiResponse.ok(service.update(id, request));
    }

    /** 报修人撤销工单。 */
    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAuthority('order:submit')")
    public ApiResponse<RepairOrderResponse> cancel(@PathVariable Long id) {
        return ApiResponse.ok(service.cancel(id));
    }

    @GetMapping("/reviewable")
    @PreAuthorize("hasAuthority('review:create')")
    public ApiResponse<List<RepairOrderResponse>> reviewable() {
        return ApiResponse.ok(service.reviewableOrders());
    }

    @GetMapping("/reviewed")
    @PreAuthorize("hasAuthority('review:create')")
    public ApiResponse<List<RepairOrderResponse>> reviewed() {
        return ApiResponse.ok(service.reviewedOrders());
    }

    @GetMapping
    @PreAuthorize("hasAuthority('order:read')")
    public ApiResponse<PageResult<RepairOrderResponse>> list(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false, defaultValue = "latest") String sort) {
        return ApiResponse.ok(service.list(page, pageSize, category, keyword, sort));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('order:read') or hasAuthority('order:pool')")
    public ApiResponse<RepairOrderResponse> detail(@PathVariable Long id) {
        return ApiResponse.ok(service.detail(id));
    }
}

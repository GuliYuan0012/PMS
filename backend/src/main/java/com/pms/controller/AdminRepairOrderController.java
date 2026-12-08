package com.pms.controller;

import com.pms.common.ApiResponse;
import com.pms.dto.request.RejectRequest;
import com.pms.dto.response.PageResult;
import com.pms.dto.response.RepairOrderResponse;
import com.pms.service.RepairOrderService;
import jakarta.validation.Valid;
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

    public AdminRepairOrderController(RepairOrderService service) {
        this.service = service;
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
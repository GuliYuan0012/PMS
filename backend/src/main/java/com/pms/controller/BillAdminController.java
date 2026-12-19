package com.pms.controller;

import com.pms.common.ApiResponse;
import com.pms.service.BillAdminService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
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

    public BillAdminController(BillAdminService service) {
        this.service = service;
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
}
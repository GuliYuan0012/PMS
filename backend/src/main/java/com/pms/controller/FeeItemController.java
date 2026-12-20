package com.pms.controller;

import com.pms.security.DataScope;
import com.pms.common.ApiResponse;
import com.pms.service.BasicDataService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 费用项管理。 */
@DataScope
@RestController
@RequestMapping("/api/admin/fee-items")
public class FeeItemController {

    private final BasicDataService service;

    public FeeItemController(BasicDataService service) {
        this.service = service;
    }

    public record FeeItemRequest(@NotBlank String name, String chargeType, @NotNull Long unitPriceFen) {
    }

    @GetMapping
    @PreAuthorize("hasAuthority('fee:read')")
    public ApiResponse<List<Map<String, Object>>> list() {
        return ApiResponse.ok(service.feeItems());
    }

    @PostMapping
    @PreAuthorize("hasAuthority('fee:manage')")
    public ApiResponse<Map<String, Object>> create(@Valid @RequestBody FeeItemRequest request) {
        return ApiResponse.ok(service.createFeeItem(request.name(), request.chargeType(),
                request.unitPriceFen()));
    }
}
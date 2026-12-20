package com.pms.controller;

import com.pms.security.DataScope;
import com.pms.common.ApiResponse;
import com.pms.service.BasicDataService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 基础数据：房屋与住户关系。 */
@DataScope
@RestController
@RequestMapping("/api/admin/houses")
public class HouseAdminController {

    private final BasicDataService service;

    public HouseAdminController(BasicDataService service) {
        this.service = service;
    }

    public record HouseRequest(@NotBlank String buildingNo, String unitNo, @NotBlank String roomNo,
                               @NotNull BigDecimal area, Long projectId) {
    }

    public record BindRequest(@NotNull Long userId, String role) {
    }

    @GetMapping
    @PreAuthorize("hasAuthority('house:read')")
    public ApiResponse<Map<String, Object>> list(@RequestParam(defaultValue = "1") int page,
                                                 @RequestParam(defaultValue = "20") int pageSize,
                                                 @RequestParam(required = false) String keyword,
                                                 @RequestParam(required = false) String status) {
        return ApiResponse.ok(service.houses(page, pageSize, keyword, status));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('house:manage')")
    public ApiResponse<Map<String, Object>> create(@Valid @RequestBody HouseRequest request) {
        return ApiResponse.ok(service.createHouse(request.buildingNo(), request.unitNo(),
                request.roomNo(), request.area(), request.projectId()));
    }

    @GetMapping("/{id}/residents")
    @PreAuthorize("hasAuthority('resident:read')")
    public ApiResponse<List<Map<String, Object>>> residents(@PathVariable Long id) {
        return ApiResponse.ok(service.residents(id));
    }

    @PostMapping("/{id}/residents")
    @PreAuthorize("hasAuthority('resident:manage')")
    public ApiResponse<Map<String, Object>> bind(@PathVariable Long id, @Valid @RequestBody BindRequest request) {
        return ApiResponse.ok(service.bindResident(id, request.userId(), request.role()));
    }

    @DeleteMapping("/{id}/residents/{residentId}")
    @PreAuthorize("hasAuthority('resident:manage')")
    public ApiResponse<Map<String, Object>> unbind(@PathVariable Long id, @PathVariable Long residentId) {
        service.unbindResident(id, residentId);
        return ApiResponse.ok(Map.of("unbound", true));
    }
}
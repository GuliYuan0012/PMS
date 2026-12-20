package com.pms.controller;

import com.pms.security.DataScope;
import com.pms.common.ApiResponse;
import com.pms.service.DeviceService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 管理端设备管理接口。 */
@DataScope
@RestController
@RequestMapping("/api/admin/devices")
public class AdminDeviceController {

    private final DeviceService service;

    public AdminDeviceController(DeviceService service) {
        this.service = service;
    }

    public record DeviceRequest(@NotBlank @Size(max = 100) String name,
                                @NotBlank String deviceType,
                                @NotNull Long projectId,
                                Long buildingId,
                                @Size(max = 200) String location,
                                @Size(max = 100) String brandModel,
                                LocalDate installDate,
                                LocalDate warrantyUntil,
                                @Size(max = 50) String ownerName,
                                String status) {
    }

    public record StatusRequest(@NotBlank String status) {
    }

    @GetMapping
    @PreAuthorize("hasAuthority('device:read')")
    public ApiResponse<Map<String, Object>> page(@RequestParam(required = false) Long projectId,
                                                 @RequestParam(required = false) String deviceType,
                                                 @RequestParam(required = false) String status,
                                                 @RequestParam(required = false) String keyword,
                                                 @RequestParam(required = false) Boolean warrantyExpiring,
                                                 @RequestParam(defaultValue = "1") int page,
                                                 @RequestParam(defaultValue = "10") int pageSize) {
        return ApiResponse.ok(service.page(projectId, deviceType, status, keyword, warrantyExpiring, page, pageSize));
    }

    @GetMapping("/warranty-expiring")
    @PreAuthorize("hasAuthority('device:read')")
    public ApiResponse<List<Map<String, Object>>> warrantyExpiring(@RequestParam(required = false) Long projectId,
                                                                   @RequestParam(required = false, defaultValue = "30") Integer days) {
        return ApiResponse.ok(service.warrantyExpiring(projectId, days));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('device:read')")
    public ApiResponse<Map<String, Object>> detail(@PathVariable Long id) {
        return ApiResponse.ok(service.detail(id));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('device:manage')")
    public ApiResponse<Map<String, Object>> create(@Valid @RequestBody DeviceRequest request) {
        return ApiResponse.ok(service.create(request.name(), request.deviceType(), request.projectId(),
                request.buildingId(), request.location(), request.brandModel(), request.installDate(),
                request.warrantyUntil(), request.ownerName()));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('device:manage')")
    public ApiResponse<Map<String, Object>> update(@PathVariable Long id, @Valid @RequestBody DeviceRequest request) {
        return ApiResponse.ok(service.update(id, request.name(), request.deviceType(), request.buildingId(),
                request.location(), request.brandModel(), request.installDate(), request.warrantyUntil(),
                request.status(), request.ownerName()));
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasAuthority('device:manage')")
    public ApiResponse<Map<String, Object>> changeStatus(@PathVariable Long id,
                                                          @Valid @RequestBody StatusRequest request) {
        return ApiResponse.ok(service.changeStatus(id, request.status()));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('device:manage')")
    public ApiResponse<Map<String, Object>> delete(@PathVariable Long id) {
        service.delete(id);
        return ApiResponse.ok(Map.of("deleted", true));
    }
}
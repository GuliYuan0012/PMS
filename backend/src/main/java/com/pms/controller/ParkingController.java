package com.pms.controller;

import com.pms.security.DataScope;
import com.pms.common.ApiResponse;
import com.pms.service.ParkingService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 管理端停车管理：车位 CRUD、车辆登记、月租续费、计费规则、出入记录。 */
@DataScope
@RestController
@RequestMapping("/api/admin/parking")
public class ParkingController {

    private final ParkingService service;

    public ParkingController(ParkingService service) {
        this.service = service;
    }

    public record SpaceRequest(@NotBlank @Size(max = 30) String code,
                               Long projectId,
                               String spaceType,
                               Long houseId,
                               String status) {
    }

    public record VehicleRequest(@NotBlank @Size(max = 20) String plateNo,
                                 String vehicleType,
                                 Long projectId,
                                 Long spaceId,
                                 Long houseId,
                                 @Size(max = 50) String ownerName,
                                 @Size(max = 20) String ownerPhone,
                                 LocalDate validUntil,
                                 String status) {
    }

    public record RenewRequest(@NotNull Integer months) {
    }

    public record RuleRequest(Long projectId,
                              Integer freeMinutes,
                              Long hourlyFeeFen,
                              Long dailyCapFen,
                              Long monthlyFeeItemId) {
    }

    public record EntryRequest(@NotBlank String plateNo, Long spaceId) {
    }

    // ================= 车位 =================

    @GetMapping("/spaces")
    @PreAuthorize("hasAuthority('parking:read')")
    public ApiResponse<Map<String, Object>> spaces(@RequestParam(required = false) Long projectId,
                                                   @RequestParam(required = false) String spaceType,
                                                   @RequestParam(required = false) String status,
                                                   @RequestParam(required = false) String keyword,
                                                   @RequestParam(defaultValue = "1") int page,
                                                   @RequestParam(defaultValue = "10") int pageSize) {
        return ApiResponse.ok(service.spacePage(projectId, spaceType, status, keyword, page, pageSize));
    }

    @GetMapping("/spaces/{id}")
    @PreAuthorize("hasAuthority('parking:read')")
    public ApiResponse<Map<String, Object>> spaceDetail(@PathVariable Long id) {
        return ApiResponse.ok(service.spaceDetail(id));
    }

    @PostMapping("/spaces")
    @PreAuthorize("hasAuthority('parking:manage')")
    public ApiResponse<Map<String, Object>> createSpace(@Valid @RequestBody SpaceRequest request) {
        return ApiResponse.ok(service.createSpace(request.code(), request.projectId(), request.spaceType(),
                request.houseId(), request.status()));
    }

    @PutMapping("/spaces/{id}")
    @PreAuthorize("hasAuthority('parking:manage')")
    public ApiResponse<Map<String, Object>> updateSpace(@PathVariable Long id,
                                                        @Valid @RequestBody SpaceRequest request) {
        return ApiResponse.ok(service.updateSpace(id, request.code(), request.spaceType(),
                request.houseId(), request.status()));
    }

    @DeleteMapping("/spaces/{id}")
    @PreAuthorize("hasAuthority('parking:manage')")
    public ApiResponse<Map<String, Object>> deleteSpace(@PathVariable Long id) {
        service.deleteSpace(id);
        return ApiResponse.ok(Map.of("deleted", true));
    }

    // ================= 车辆 =================

    @GetMapping("/vehicles")
    @PreAuthorize("hasAuthority('parking:read')")
    public ApiResponse<Map<String, Object>> vehicles(@RequestParam(required = false) Long projectId,
                                                     @RequestParam(required = false) String vehicleType,
                                                     @RequestParam(required = false) String status,
                                                     @RequestParam(required = false) String keyword,
                                                     @RequestParam(defaultValue = "1") int page,
                                                     @RequestParam(defaultValue = "10") int pageSize) {
        return ApiResponse.ok(service.vehiclePage(projectId, vehicleType, status, keyword, page, pageSize));
    }

    @GetMapping("/vehicles/{id}")
    @PreAuthorize("hasAuthority('parking:read')")
    public ApiResponse<Map<String, Object>> vehicleDetail(@PathVariable Long id) {
        return ApiResponse.ok(service.vehicleDetail(id));
    }

    @PostMapping("/vehicles")
    @PreAuthorize("hasAuthority('parking:manage')")
    public ApiResponse<Map<String, Object>> createVehicle(@Valid @RequestBody VehicleRequest request) {
        return ApiResponse.ok(service.createVehicle(request.plateNo(), request.vehicleType(), request.projectId(),
                request.spaceId(), request.houseId(), request.ownerName(), request.ownerPhone(),
                request.validUntil(), request.status()));
    }

    @PutMapping("/vehicles/{id}")
    @PreAuthorize("hasAuthority('parking:manage')")
    public ApiResponse<Map<String, Object>> updateVehicle(@PathVariable Long id,
                                                          @Valid @RequestBody VehicleRequest request) {
        return ApiResponse.ok(service.updateVehicle(id, request.plateNo(), request.vehicleType(), request.spaceId(),
                request.houseId(), request.ownerName(), request.ownerPhone(), request.validUntil(), request.status()));
    }

    @DeleteMapping("/vehicles/{id}")
    @PreAuthorize("hasAuthority('parking:manage')")
    public ApiResponse<Map<String, Object>> deleteVehicle(@PathVariable Long id) {
        service.deleteVehicle(id);
        return ApiResponse.ok(Map.of("deleted", true));
    }

    /** 月租续费：生成 fee_item 对应账单并延长有效期。 */
    @PostMapping("/vehicles/{id}/renew")
    @PreAuthorize("hasAuthority('parking:manage')")
    public ApiResponse<Map<String, Object>> renew(@PathVariable Long id, @Valid @RequestBody RenewRequest request) {
        return ApiResponse.ok(service.renew(id, request.months()));
    }

    /** 手动触发月租到期降级（定时任务每天/每小时同逻辑）。 */
    @PostMapping("/vehicles/downgrade")
    @PreAuthorize("hasAuthority('parking:manage')")
    public ApiResponse<Map<String, Object>> downgrade() {
        return ApiResponse.ok(Map.of("downgraded", service.downgradeExpired()));
    }

    // ================= 计费规则 =================

    @GetMapping("/rules")
    @PreAuthorize("hasAuthority('parking:read')")
    public ApiResponse<Map<String, Object>> rule(@RequestParam(required = false) Long projectId) {
        return ApiResponse.ok(service.getRule(projectId));
    }

    @PutMapping("/rules")
    @PreAuthorize("hasAuthority('parking:manage')")
    public ApiResponse<Map<String, Object>> updateRule(@RequestBody RuleRequest request) {
        return ApiResponse.ok(service.updateRule(request.projectId(), request.freeMinutes(), request.hourlyFeeFen(),
                request.dailyCapFen(), request.monthlyFeeItemId()));
    }

    // ================= 出入记录 =================

    @GetMapping("/entries")
    @PreAuthorize("hasAuthority('parking:read')")
    public ApiResponse<Map<String, Object>> entries(@RequestParam(required = false) Long projectId,
                                                    @RequestParam(required = false) String plateNo,
                                                    @RequestParam(required = false) String status,
                                                    @RequestParam(defaultValue = "1") int page,
                                                    @RequestParam(defaultValue = "10") int pageSize) {
        return ApiResponse.ok(service.entryPage(projectId, plateNo, status, page, pageSize));
    }

    @GetMapping("/entries/{id}")
    @PreAuthorize("hasAuthority('parking:read')")
    public ApiResponse<Map<String, Object>> entryDetail(@PathVariable Long id) {
        return ApiResponse.ok(service.entryDetail(id));
    }

    @PostMapping("/entries")
    @PreAuthorize("hasAuthority('parking:manage')")
    public ApiResponse<Map<String, Object>> entry(@Valid @RequestBody EntryRequest request) {
        return ApiResponse.ok(service.entry(request.plateNo(), request.spaceId()));
    }

    @PostMapping("/entries/{id}/exit")
    @PreAuthorize("hasAuthority('parking:manage')")
    public ApiResponse<Map<String, Object>> exit(@PathVariable Long id) {
        return ApiResponse.ok(service.exit(id));
    }
}

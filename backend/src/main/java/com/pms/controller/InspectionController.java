package com.pms.controller;

import com.pms.security.DataScope;
import com.pms.common.ApiResponse;
import com.pms.service.InspectionService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;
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

/** 管理端巡检：计划 CRUD、任务生成、巡检记录提交（异常自动生成工单）。 */
@DataScope
@RestController
@RequestMapping("/api/admin/inspection")
public class InspectionController {

    private final InspectionService service;

    public InspectionController(InspectionService service) {
        this.service = service;
    }

    public record PlanRequest(@NotBlank @Size(max = 100) String name,
                              Long deviceId,
                              @NotNull Long projectId,
                              @Size(max = 200) String area,
                              @NotBlank String inspectionType,
                              @Size(max = 50) String ownerName,
                              @Size(max = 64) String cronExpr,
                              String status) {
    }

    public record StatusRequest(@NotBlank String status) {
    }

    public record RecordRequest(@NotNull Long planId,
                                Long taskId,
                                LocalDateTime inspectedAt,
                                @NotBlank String result,
                                @Size(max = 500) String abnormalDesc,
                                List<String> images) {
    }

    // ---------------- 计划 ----------------

    @GetMapping("/plans")
    @PreAuthorize("hasAuthority('inspection:read')")
    public ApiResponse<Map<String, Object>> plans(@RequestParam(required = false) Long projectId,
                                                  @RequestParam(required = false) String status,
                                                  @RequestParam(required = false) String inspectionType,
                                                  @RequestParam(required = false) String keyword,
                                                  @RequestParam(defaultValue = "1") int page,
                                                  @RequestParam(defaultValue = "10") int pageSize) {
        return ApiResponse.ok(service.planPage(projectId, status, inspectionType, keyword, page, pageSize));
    }

    @GetMapping("/plans/{id}")
    @PreAuthorize("hasAuthority('inspection:read')")
    public ApiResponse<Map<String, Object>> planDetail(@PathVariable Long id) {
        return ApiResponse.ok(service.planDetail(id));
    }

    @PostMapping("/plans")
    @PreAuthorize("hasAuthority('inspection:manage')")
    public ApiResponse<Map<String, Object>> createPlan(@Valid @RequestBody PlanRequest request) {
        return ApiResponse.ok(service.createPlan(request.name(), request.deviceId(), request.projectId(),
                request.area(), request.inspectionType(), request.ownerName(), request.cronExpr(), request.status()));
    }

    @PutMapping("/plans/{id}")
    @PreAuthorize("hasAuthority('inspection:manage')")
    public ApiResponse<Map<String, Object>> updatePlan(@PathVariable Long id,
                                                       @Valid @RequestBody PlanRequest request) {
        return ApiResponse.ok(service.updatePlan(id, request.name(), request.deviceId(), request.area(),
                request.inspectionType(), request.ownerName(), request.cronExpr(), request.status()));
    }

    @PatchMapping("/plans/{id}/status")
    @PreAuthorize("hasAuthority('inspection:manage')")
    public ApiResponse<Map<String, Object>> changeStatus(@PathVariable Long id,
                                                          @Valid @RequestBody StatusRequest request) {
        return ApiResponse.ok(service.changePlanStatus(id, request.status()));
    }

    @DeleteMapping("/plans/{id}")
    @PreAuthorize("hasAuthority('inspection:manage')")
    public ApiResponse<Map<String, Object>> deletePlan(@PathVariable Long id) {
        service.deletePlan(id);
        return ApiResponse.ok(Map.of("deleted", true));
    }

    /** 手动触发该计划本周期任务（已存在则不重复生成）。 */
    @PostMapping("/plans/{id}/generate")
    @PreAuthorize("hasAuthority('inspection:manage')")
    public ApiResponse<Map<String, Object>> generate(@PathVariable Long id) {
        int created = service.generateForPlan(id);
        return ApiResponse.ok(Map.of("created", created));
    }

    /** 手动触发全部启用计划（定时任务同逻辑）。 */
    @PostMapping("/generate")
    @PreAuthorize("hasAuthority('inspection:manage')")
    public ApiResponse<Map<String, Object>> generateAll() {
        int created = service.generateAllActive();
        return ApiResponse.ok(Map.of("created", created));
    }

    // ---------------- 任务 ----------------

    @GetMapping("/tasks")
    @PreAuthorize("hasAuthority('inspection:read')")
    public ApiResponse<Map<String, Object>> tasks(@RequestParam(required = false) Long projectId,
                                                  @RequestParam(required = false) String status,
                                                  @RequestParam(defaultValue = "1") int page,
                                                  @RequestParam(defaultValue = "10") int pageSize) {
        return ApiResponse.ok(service.taskPage(projectId, status, page, pageSize));
    }

    // ---------------- 记录 ----------------

    @GetMapping("/records")
    @PreAuthorize("hasAuthority('inspection:read')")
    public ApiResponse<Map<String, Object>> records(@RequestParam(required = false) Long projectId,
                                                    @RequestParam(required = false) Long planId,
                                                    @RequestParam(required = false) String result,
                                                    @RequestParam(defaultValue = "1") int page,
                                                    @RequestParam(defaultValue = "10") int pageSize) {
        return ApiResponse.ok(service.recordPage(projectId, planId, result, page, pageSize));
    }

    @GetMapping("/records/{id}")
    @PreAuthorize("hasAuthority('inspection:read')")
    public ApiResponse<Map<String, Object>> recordDetail(@PathVariable Long id) {
        return ApiResponse.ok(service.recordDetail(id));
    }

    @PostMapping("/records")
    @PreAuthorize("hasAuthority('inspection:manage')")
    public ApiResponse<Map<String, Object>> submitRecord(@Valid @RequestBody RecordRequest request) {
        return ApiResponse.ok(service.submitRecord(request.planId(), request.taskId(), request.inspectedAt(),
                request.result(), request.abnormalDesc(), request.images()));
    }
}
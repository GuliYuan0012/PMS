package com.pms.controller;

import com.pms.security.DataScope;
import com.pms.common.ApiResponse;
import com.pms.service.RenovationService;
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
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 管理端装修备案：提交、审核、巡查、验收（退押金）、违规（关联 incident）。 */
@DataScope
@RestController
@RequestMapping("/api/admin/renovations")
public class RenovationController {

    private final RenovationService service;

    public RenovationController(RenovationService service) {
        this.service = service;
    }

    public record RenovationRequest(@NotNull Long houseId,
                                    @NotBlank @Size(max = 50) String ownerName,
                                    @Size(max = 100) String companyName,
                                    @NotNull LocalDate startDate,
                                    @NotNull LocalDate endDate,
                                    Long depositFen) {
    }

    public record ReviewRequest(@NotNull Boolean approved, @Size(max = 500) String remark) {
    }

    public record PatrolRequest(@NotBlank @Size(max = 500) String content) {
    }

    public record AcceptRequest(@NotBlank @Size(max = 500) String acceptanceNote) {
    }

    public record ViolationRequest(@NotBlank @Size(max = 500) String description) {
    }

    @GetMapping("/records")
    @PreAuthorize("hasAuthority('renovation:read')")
    public ApiResponse<Map<String, Object>> records(@RequestParam(required = false) Long projectId,
                                                    @RequestParam(required = false) Long houseId,
                                                    @RequestParam(required = false) String status,
                                                    @RequestParam(required = false) String keyword,
                                                    @RequestParam(defaultValue = "1") int page,
                                                    @RequestParam(defaultValue = "10") int pageSize) {
        return ApiResponse.ok(service.page(projectId, houseId, status, keyword, page, pageSize));
    }

    @GetMapping("/records/{id}")
    @PreAuthorize("hasAuthority('renovation:read')")
    public ApiResponse<Map<String, Object>> detail(@PathVariable Long id) {
        return ApiResponse.ok(service.detail(id));
    }

    @PostMapping("/records")
    @PreAuthorize("hasAuthority('renovation:manage')")
    public ApiResponse<Map<String, Object>> create(@Valid @RequestBody RenovationRequest request) {
        return ApiResponse.ok(service.create(request.houseId(), request.ownerName(), request.companyName(),
                request.startDate(), request.endDate(), request.depositFen()));
    }

    @PutMapping("/records/{id}")
    @PreAuthorize("hasAuthority('renovation:manage')")
    public ApiResponse<Map<String, Object>> update(@PathVariable Long id,
                                                   @Valid @RequestBody RenovationRequest request) {
        return ApiResponse.ok(service.update(id, request.ownerName(), request.companyName(),
                request.startDate(), request.endDate(), request.depositFen()));
    }

    @DeleteMapping("/records/{id}")
    @PreAuthorize("hasAuthority('renovation:manage')")
    public ApiResponse<Map<String, Object>> delete(@PathVariable Long id) {
        service.delete(id);
        return ApiResponse.ok(Map.of("deleted", true));
    }

    /** 审核：通过 → 施工中 + 房屋标记 RENOVATING；驳回 → REJECTED。 */
    @PostMapping("/records/{id}/review")
    @PreAuthorize("hasAuthority('renovation:manage')")
    public ApiResponse<Map<String, Object>> review(@PathVariable Long id, @Valid @RequestBody ReviewRequest request) {
        return ApiResponse.ok(service.review(id, request.approved(), request.remark()));
    }

    @PostMapping("/records/{id}/patrols")
    @PreAuthorize("hasAuthority('renovation:manage')")
    public ApiResponse<Map<String, Object>> patrol(@PathVariable Long id, @Valid @RequestBody PatrolRequest request) {
        return ApiResponse.ok(service.patrol(id, request.content()));
    }

    @GetMapping("/records/{id}/patrols")
    @PreAuthorize("hasAuthority('renovation:read')")
    public ApiResponse<List<Map<String, Object>>> patrols(@PathVariable Long id) {
        return ApiResponse.ok(service.patrols(id));
    }

    /** 验收：施工中 → 已验收，恢复房屋状态，押金生成退款流水。 */
    @PostMapping("/records/{id}/accept")
    @PreAuthorize("hasAuthority('renovation:manage')")
    public ApiResponse<Map<String, Object>> accept(@PathVariable Long id, @Valid @RequestBody AcceptRequest request) {
        return ApiResponse.ok(service.accept(id, request.acceptanceNote()));
    }

    /** 违规：状态置 VIOLATION 并生成 incident 事件。 */
    @PostMapping("/records/{id}/violation")
    @PreAuthorize("hasAuthority('renovation:manage')")
    public ApiResponse<Map<String, Object>> violation(@PathVariable Long id,
                                                      @Valid @RequestBody ViolationRequest request) {
        return ApiResponse.ok(service.violation(id, request.description()));
    }
}

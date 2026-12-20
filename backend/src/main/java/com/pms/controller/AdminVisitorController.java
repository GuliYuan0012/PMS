package com.pms.controller;

import com.pms.security.DataScope;
import com.pms.common.ApiResponse;
import com.pms.service.VisitorService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 管理端访客审核与门岗核验接口。 */
@DataScope
@RestController
@RequestMapping("/api/admin/visitors")
public class AdminVisitorController {

    private final VisitorService service;

    public AdminVisitorController(VisitorService service) {
        this.service = service;
    }

    public record VerifyRequest(@NotBlank String passCode) {
    }

    @GetMapping
    @PreAuthorize("hasAuthority('visitor:verify')")
    public ApiResponse<Map<String, Object>> list(@RequestParam(required = false) String status,
                                                 @RequestParam(required = false) String keyword,
                                                 @RequestParam(defaultValue = "1") int page,
                                                 @RequestParam(defaultValue = "20") int pageSize) {
        return ApiResponse.ok(service.adminList(status, keyword, page, pageSize));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('visitor:verify')")
    public ApiResponse<Map<String, Object>> detail(@PathVariable Long id) {
        return ApiResponse.ok(service.detail(id));
    }

    @PostMapping("/{id}/approve")
    @PreAuthorize("hasAuthority('visitor:verify')")
    public ApiResponse<Map<String, Object>> approve(@PathVariable Long id) {
        return ApiResponse.ok(service.review(id, "approve"));
    }

    @PostMapping("/{id}/reject")
    @PreAuthorize("hasAuthority('visitor:verify')")
    public ApiResponse<Map<String, Object>> reject(@PathVariable Long id) {
        return ApiResponse.ok(service.review(id, "reject"));
    }

    /** 门岗核验：按预约码查状态并标记到访。 */
    @PostMapping("/verify")
    @PreAuthorize("hasAuthority('visitor:verify')")
    public ApiResponse<Map<String, Object>> verify(@Valid @RequestBody VerifyRequest request) {
        return ApiResponse.ok(service.verify(request.passCode()));
    }
}
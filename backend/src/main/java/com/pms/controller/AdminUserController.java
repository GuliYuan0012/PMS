package com.pms.controller;

import com.pms.common.ApiResponse;
import com.pms.dto.response.AdminUserResponse;
import com.pms.dto.response.PageResult;
import com.pms.service.AdminUserService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 用户管理接口。 */
@RestController
@RequestMapping("/api/admin/users")
public class AdminUserController {

    private final AdminUserService service;

    public AdminUserController(AdminUserService service) {
        this.service = service;
    }

    public record StatusRequest(@NotBlank String status) {
    }

    @GetMapping
    @PreAuthorize("hasAuthority('user:read')")
    public ApiResponse<PageResult<AdminUserResponse>> list(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String userType,
            @RequestParam(required = false) String status) {
        return ApiResponse.ok(service.list(page, pageSize, keyword, userType, status));
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasAuthority('user:disable')")
    public ApiResponse<AdminUserResponse> updateStatus(@PathVariable Long id,
                                                       @Valid @RequestBody StatusRequest request) {
        return ApiResponse.ok(service.updateStatus(id, request.status()));
    }
}
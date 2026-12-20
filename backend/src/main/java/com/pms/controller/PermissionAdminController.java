package com.pms.controller;

import com.pms.security.DataScope;
import com.pms.common.ApiResponse;
import com.pms.service.PermissionAdminService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 权限配置接口（仅超管）。 */
@DataScope
@RestController
@RequestMapping("/api/admin/permissions")
public class PermissionAdminController {

    private final PermissionAdminService service;

    public PermissionAdminController(PermissionAdminService service) {
        this.service = service;
    }

    public record RolePermissionRequest(@Valid List<String> codes) {
    }

    @GetMapping
    @PreAuthorize("hasAuthority('role:assign')")
    public ApiResponse<Map<String, Object>> matrix() {
        return ApiResponse.ok(service.matrix());
    }

    @PutMapping("/{role}")
    @PreAuthorize("hasAuthority('role:assign')")
    public ApiResponse<Map<String, List<String>>> update(@PathVariable String role,
                                                         @RequestBody RolePermissionRequest request) {
        return ApiResponse.ok(service.updateRole(role, request.codes()));
    }
}
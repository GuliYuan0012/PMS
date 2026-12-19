package com.pms.controller;

import com.pms.common.ApiResponse;
import com.pms.common.ExcelExportUtil;
import com.pms.dto.response.AdminUserResponse;
import com.pms.dto.response.PageResult;
import com.pms.security.OwnershipChecker;
import com.pms.service.AdminUserService;
import com.pms.service.AuditLogService;
import com.pms.service.ExportService;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.io.IOException;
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
    private final ExportService exportService;
    private final AuditLogService auditLogService;
    private final OwnershipChecker ownershipChecker;

    public AdminUserController(AdminUserService service, ExportService exportService,
                               AuditLogService auditLogService, OwnershipChecker ownershipChecker) {
        this.service = service;
        this.exportService = exportService;
        this.auditLogService = auditLogService;
        this.ownershipChecker = ownershipChecker;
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

    /** 业主列表导出（默认只导出住户 RESIDENT；分批流式 xlsx，文件名含时间戳）。 */
    @GetMapping("/export")
    @PreAuthorize("hasAuthority('user:read')")
    public void export(@RequestParam(required = false) String keyword,
                       @RequestParam(required = false) String userType,
                       @RequestParam(required = false) String status,
                       HttpServletResponse response) throws IOException {
        String type = (userType == null || userType.isBlank()) ? "RESIDENT" : userType;
        String[] headers = {"用户ID", "手机号", "姓名", "用户类型", "员工角色", "状态", "注册时间"};
        int rows = ExcelExportUtil.export(response, "owners", "业主列表", headers,
                (offset, limit) -> exportService.userRows(keyword, type, status, offset, limit));
        auditLogService.record(ownershipChecker.currentUserId(), "EXPORT_OWNERS", "sys_user",
                "rows=" + rows + ",userType=" + type + ",status=" + status + ",keyword=" + keyword);
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasAuthority('user:disable')")
    public ApiResponse<AdminUserResponse> updateStatus(@PathVariable Long id,
                                                       @Valid @RequestBody StatusRequest request) {
        return ApiResponse.ok(service.updateStatus(id, request.status()));
    }
}

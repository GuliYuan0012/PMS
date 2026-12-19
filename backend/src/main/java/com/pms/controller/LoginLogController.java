package com.pms.controller;

import com.pms.common.ApiResponse;
import com.pms.common.ExcelExportUtil;
import com.pms.security.OwnershipChecker;
import com.pms.service.AuditLogService;
import com.pms.service.LoginLogService;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 管理端登录日志查询与导出（成功/失败/锁定；不记录密码）。 */
@RestController
@RequestMapping("/api/admin/login-logs")
public class LoginLogController {

    private final LoginLogService service;
    private final AuditLogService auditLogService;
    private final OwnershipChecker ownershipChecker;

    public LoginLogController(LoginLogService service, AuditLogService auditLogService,
                              OwnershipChecker ownershipChecker) {
        this.service = service;
        this.auditLogService = auditLogService;
        this.ownershipChecker = ownershipChecker;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('loginlog:read')")
    public ApiResponse<Map<String, Object>> list(@RequestParam(required = false) String phone,
                                                 @RequestParam(required = false) String result,
                                                 @RequestParam(required = false) Long userId,
                                                 @RequestParam(required = false) String ip,
                                                 @RequestParam(required = false) String startDate,
                                                 @RequestParam(required = false) String endDate,
                                                 @RequestParam(defaultValue = "1") int page,
                                                 @RequestParam(defaultValue = "20") int pageSize) {
        return ApiResponse.ok(service.page(phone, result, userId, ip, startDate, endDate, page, pageSize));
    }

    /** 登录日志导出（导出动作写 EXPORT_LOGIN_LOGS 审计）。 */
    @GetMapping("/export")
    @PreAuthorize("hasAuthority('loginlog:export')")
    public void export(@RequestParam(required = false) String phone,
                       @RequestParam(required = false) String result,
                       @RequestParam(required = false) Long userId,
                       @RequestParam(required = false) String ip,
                       @RequestParam(required = false) String startDate,
                       @RequestParam(required = false) String endDate,
                       HttpServletResponse response) throws IOException {
        String[] headers = {"日志ID", "用户ID", "手机号", "姓名", "IP", "User-Agent", "结果", "原因", "时间"};
        int rows = ExcelExportUtil.export(response, "login-logs", "登录日志", headers,
                (offset, limit) -> service.exportRows(phone, result, userId, ip, startDate, endDate, offset, limit));
        auditLogService.record(ownershipChecker.currentUserId(), "EXPORT_LOGIN_LOGS", "login_log",
                "rows=" + rows + ",phone=" + phone + ",result=" + result + ",start=" + startDate + ",end=" + endDate);
    }
}

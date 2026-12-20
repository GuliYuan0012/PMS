package com.pms.controller;

import com.pms.security.DataScope;
import com.pms.audit.Audit;
import com.pms.common.ApiResponse;
import com.pms.common.BizException;
import com.pms.common.ErrorCode;
import com.pms.common.SensitiveMasker;
import com.pms.security.OwnershipChecker;
import com.pms.service.AuditLogService;
import com.pms.sms.SmsDispatchService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 管理端外部通道（短信）：模板配置、发送记录、手动重试。 */
@DataScope
@RestController
@RequestMapping("/api/admin/sms")
public class SmsAdminController {

    private final JdbcTemplate jdbc;
    private final SmsDispatchService dispatchService;
    private final AuditLogService auditLogService;
    private final OwnershipChecker ownershipChecker;

    public SmsAdminController(JdbcTemplate jdbc, SmsDispatchService dispatchService,
                              AuditLogService auditLogService, OwnershipChecker ownershipChecker) {
        this.jdbc = jdbc;
        this.dispatchService = dispatchService;
        this.auditLogService = auditLogService;
        this.ownershipChecker = ownershipChecker;
    }

    public record TemplateRequest(@NotBlank @Size(max = 500) String contentTemplate, Boolean enabled) {
    }

    @GetMapping("/templates")
    @PreAuthorize("hasAuthority('notification:read')")
    public ApiResponse<List<Map<String, Object>>> templates() {
        return ApiResponse.ok(jdbc.queryForList(
                "select id, code, channel, content_template, enabled, updated_at from notification_template order by id"));
    }

    @PutMapping("/templates/{code}")
    @PreAuthorize("hasAuthority('notification:manage')")
    @Audit(module = "sms", action = "SMS_TEMPLATE_UPDATE", target = "notification_template", idParam = 0)
    public ApiResponse<Map<String, Object>> updateTemplate(@PathVariable String code,
                                                           @Valid @RequestBody TemplateRequest request) {
        Integer exists = jdbc.queryForObject(
                "select count(*) from notification_template where code = ? and channel = 'SMS'", Integer.class, code);
        if (exists == null || exists == 0) {
            throw new BizException(ErrorCode.NOT_FOUND, "模板不存在：" + code);
        }
        int enabled = Boolean.FALSE.equals(request.enabled()) ? 0 : 1;
        jdbc.update("update notification_template set content_template = ?, enabled = ? where code = ? and channel = 'SMS'",
                request.contentTemplate().trim(), enabled, code);
        return ApiResponse.ok(jdbc.queryForMap(
                "select id, code, channel, content_template, enabled, updated_at from notification_template where code = ?",
                code));
    }

    @GetMapping("/records")
    @PreAuthorize("hasAuthority('notification:manage')")
    public ApiResponse<Map<String, Object>> records(@RequestParam(required = false) String status,
                                                    @RequestParam(required = false) Long userId,
                                                    @RequestParam(defaultValue = "1") int page,
                                                    @RequestParam(defaultValue = "20") int pageSize) {
        int p = Math.max(page, 1);
        int size = Math.min(Math.max(pageSize, 1), 50);
        StringBuilder sql = new StringBuilder(
                "select id, notification_id, user_id, channel, phone, template_code, content, status, attempts, "
                        + "last_error, next_retry_at, sent_at, created_at from notification_send_record where 1=1");
        List<Object> args = new ArrayList<>();
        if (status != null && !status.isBlank()) {
            sql.append(" and status = ?");
            args.add(status.trim().toUpperCase());
        }
        if (userId != null) {
            sql.append(" and user_id = ?");
            args.add(userId);
        }
        sql.append(" order by id desc");
        List<Map<String, Object>> all = jdbc.queryForList(sql.toString(), args.toArray());
        int from = Math.min((p - 1) * size, all.size());
        int to = Math.min(from + size, all.size());
        SensitiveMasker.maskRows(all, "phone");
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("list", all.subList(from, to));
        out.put("total", all.size());
        return ApiResponse.ok(out);
    }

    /** 手动触发失败重试（定时任务同逻辑）。 */
    @PostMapping("/retry")
    @PreAuthorize("hasAuthority('notification:manage')")
    @Audit(module = "sms", action = "SMS_RETRY", target = "notification_send_record", idParam = -2)
    public ApiResponse<Map<String, Object>> retry() {
        return ApiResponse.ok(dispatchService.retryFailed());
    }
}

package com.pms.controller;

import com.pms.security.DataScope;
import com.pms.audit.Audit;
import com.pms.common.ApiResponse;
import com.pms.security.UserPrincipal;
import com.pms.service.NotificationService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import java.util.List;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 站内消息：列表（按类型筛选）、未读数、标记已读、批量已读。 */
@DataScope
@RestController
@RequestMapping("/api/notifications")
public class NotificationController {

    private final NotificationService service;

    public NotificationController(NotificationService service) {
        this.service = service;
    }

    public record ReadBatchRequest(@NotEmpty List<Long> ids) {
    }

    @GetMapping
    @PreAuthorize("hasAuthority('notification:read')")
    public ApiResponse<Map<String, Object>> list(@AuthenticationPrincipal UserPrincipal principal,
                                                 @RequestParam(required = false) String type,
                                                 @RequestParam(required = false) Boolean unreadOnly,
                                                 @RequestParam(defaultValue = "1") int page,
                                                 @RequestParam(defaultValue = "10") int pageSize) {
        return ApiResponse.ok(service.page(principal.userId(), type, unreadOnly, page, pageSize));
    }

    @GetMapping("/unread-count")
    @PreAuthorize("hasAuthority('notification:read')")
    public ApiResponse<Map<String, Object>> unreadCount(@AuthenticationPrincipal UserPrincipal principal) {
        return ApiResponse.ok(Map.of("count", service.unreadCount(principal.userId())));
    }

    @Audit(module = "notification", action = "NOTIFICATION_READ", target = "notification", idParam = 0)
    @PostMapping("/{id}/read")
    @PreAuthorize("hasAuthority('notification:read')")
    public ApiResponse<Map<String, Object>> read(@AuthenticationPrincipal UserPrincipal principal,
                                                 @PathVariable Long id) {
        return ApiResponse.ok(service.markRead(principal.userId(), id));
    }

    @Audit(module = "notification", action = "NOTIFICATION_READ_ALL", target = "notification", idParam = -2)
    @PostMapping("/read-all")
    @PreAuthorize("hasAuthority('notification:read')")
    public ApiResponse<Map<String, Object>> readAll(@AuthenticationPrincipal UserPrincipal principal) {
        return ApiResponse.ok(service.readAll(principal.userId()));
    }

    @Audit(module = "notification", action = "NOTIFICATION_READ_BATCH", target = "notification", idParam = -2)
    @PostMapping("/read-batch")
    @PreAuthorize("hasAuthority('notification:read')")
    public ApiResponse<Map<String, Object>> readBatch(@AuthenticationPrincipal UserPrincipal principal,
                                                      @Valid @RequestBody ReadBatchRequest request) {
        return ApiResponse.ok(service.readBatch(principal.userId(), request.ids()));
    }
}
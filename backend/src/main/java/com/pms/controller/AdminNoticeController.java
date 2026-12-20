package com.pms.controller;

import com.pms.security.DataScope;
import com.pms.common.ApiResponse;
import com.pms.security.UserPrincipal;
import com.pms.service.NoticeService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 管理端公告接口：CRUD + 发布 / 撤回。 */
@DataScope
@RestController
@RequestMapping("/api/admin/notices")
public class AdminNoticeController {

    private final NoticeService service;

    public AdminNoticeController(NoticeService service) {
        this.service = service;
    }

    public record NoticeRequest(@NotBlank @Size(max = 100) String title,
                                @NotBlank @Size(max = 50000) String content,
                                String scopeType,
                                String scopeValue,
                                String status) {
    }

    public record UpdateRequest(@NotBlank @Size(max = 100) String title,
                                @NotBlank @Size(max = 50000) String content,
                                String scopeType,
                                String scopeValue) {
    }

    @GetMapping
    @PreAuthorize("hasAuthority('notice:read') or hasAuthority('notice:publish')")
    public ApiResponse<Map<String, Object>> list(@RequestParam(required = false) String status,
                                                  @RequestParam(required = false) String keyword,
                                                  @RequestParam(defaultValue = "1") int page,
                                                  @RequestParam(defaultValue = "20") int pageSize) {
        return ApiResponse.ok(service.adminList(status, keyword, page, pageSize));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('notice:read') or hasAuthority('notice:publish')")
    public ApiResponse<Map<String, Object>> detail(@PathVariable Long id) {
        return ApiResponse.ok(service.adminDetail(id));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('notice:publish')")
    public ApiResponse<Map<String, Object>> create(@Valid @RequestBody NoticeRequest request) {
        return ApiResponse.ok(service.create(request.title(), request.content(),
                request.scopeType(), request.scopeValue(), request.status()));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('notice:publish')")
    public ApiResponse<Map<String, Object>> update(@PathVariable Long id,
                                                   @Valid @RequestBody UpdateRequest request) {
        return ApiResponse.ok(service.update(id, request.title(), request.content(),
                request.scopeType(), request.scopeValue()));
    }

    @PostMapping("/{id}/publish")
    @PreAuthorize("hasAuthority('notice:publish')")
    public ApiResponse<Map<String, Object>> publish(@PathVariable Long id) {
        return ApiResponse.ok(service.publish(id));
    }

    @PostMapping("/{id}/revoke")
    @PreAuthorize("hasAuthority('notice:publish')")
    public ApiResponse<Map<String, Object>> revoke(@PathVariable Long id) {
        return ApiResponse.ok(service.revoke(id));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('notice:publish')")
    public ApiResponse<Map<String, Object>> delete(@PathVariable Long id) {
        service.delete(id);
        return ApiResponse.ok(Map.of("deleted", true));
    }

    /** 阅读记录明细（谁读过）。 */
    @GetMapping("/{id}/reads")
    @PreAuthorize("hasAuthority('notice:read') or hasAuthority('notice:publish')")
    public ApiResponse<List<Map<String, Object>>> reads(@PathVariable Long id) {
        return ApiResponse.ok(service.readers(id));
    }
}
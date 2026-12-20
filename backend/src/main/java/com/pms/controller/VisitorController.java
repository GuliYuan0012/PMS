package com.pms.controller;

import com.pms.security.DataScope;
import com.pms.common.ApiResponse;
import com.pms.security.UserPrincipal;
import com.pms.service.VisitorService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 住户端访客预约接口。 */
@DataScope
@RestController
@RequestMapping("/api/visitors")
public class VisitorController {

    private final VisitorService service;

    public VisitorController(VisitorService service) {
        this.service = service;
    }

    public record RegisterRequest(@NotNull Long houseId,
                                  @NotBlank @Size(max = 50) String visitorName,
                                  @NotBlank @Pattern(regexp = "^1\\d{10}$", message = "访客手机号格式不正确") String visitorPhone,
                                  @NotNull LocalDateTime visitAt) {
    }

    @PostMapping
    @PreAuthorize("hasAuthority('visitor:register')")
    public ApiResponse<Map<String, Object>> register(@Valid @RequestBody RegisterRequest request) {
        return ApiResponse.ok(service.register(request.houseId(), request.visitorName(),
                request.visitorPhone(), request.visitAt()));
    }

    @GetMapping("/my")
    @PreAuthorize("hasAuthority('visitor:read')")
    public ApiResponse<Map<String, Object>> my(@AuthenticationPrincipal UserPrincipal principal,
                                               @RequestParam(required = false) String status,
                                               @RequestParam(defaultValue = "1") int page,
                                               @RequestParam(defaultValue = "20") int pageSize) {
        return ApiResponse.ok(service.myVisitors(principal.userId(), status, page, pageSize));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('visitor:read')")
    public ApiResponse<Map<String, Object>> detail(@AuthenticationPrincipal UserPrincipal principal,
                                                   @PathVariable Long id) {
        return ApiResponse.ok(service.detail(id));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('visitor:register')")
    public ApiResponse<Map<String, Object>> update(@PathVariable Long id, @Valid @RequestBody RegisterRequest request) {
        return ApiResponse.ok(service.update(id, request.visitorName(), request.visitorPhone(), request.visitAt()));
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAuthority('visitor:register')")
    public ApiResponse<Map<String, Object>> cancel(@PathVariable Long id) {
        service.cancel(id);
        return ApiResponse.ok(Map.of("cancelled", true));
    }
}
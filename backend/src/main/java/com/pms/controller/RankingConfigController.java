package com.pms.controller;

import com.pms.security.DataScope;
import com.pms.common.ApiResponse;
import com.pms.dto.request.RankingConfigRequest;
import com.pms.security.UserPrincipal;
import com.pms.service.RankingConfigService;
import jakarta.validation.Valid;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 排名配置管理接口。 */
@DataScope
@RestController
@RequestMapping("/api/admin/ranking-config")
public class RankingConfigController {

    private final RankingConfigService service;

    public RankingConfigController(RankingConfigService service) {
        this.service = service;
    }

    /** 管理员与超管均可查看。 */
    @GetMapping
    @PreAuthorize("hasAuthority('ranking:read') or hasAuthority('ranking:config')")
    public ApiResponse<Map<String, String>> list() {
        return ApiResponse.ok(service.list());
    }

    /** 手动触发全量重算（运维/演示用）。 */
    @PostMapping("/recalculate")
    @PreAuthorize("hasAuthority('ranking:config')")
    public ApiResponse<Map<String, Object>> recalculate() {
        service.recalculateAll();
        return ApiResponse.ok(Map.of("triggered", true));
    }

    /** 仅超管可改。 */
    @PutMapping
    @PreAuthorize("hasAuthority('ranking:config')")
    public ApiResponse<Map<String, String>> update(@Valid @RequestBody RankingConfigRequest request,
                                                   @AuthenticationPrincipal UserPrincipal principal) {
        double[] weights = {request.rating(), request.sample(), request.completion(),
                request.speed(), request.reputation()};
        return ApiResponse.ok(service.update(weights, principal.userId()));
    }
}
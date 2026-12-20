package com.pms.controller;

import com.pms.security.DataScope;
import com.pms.audit.Audit;
import com.pms.common.ApiResponse;
import com.pms.service.FlowEngine;
import java.util.List;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 状态流转矩阵查看 / 配置重载（ADMIN）。 */
@DataScope
@RestController
@RequestMapping("/api/admin/flows")
public class FlowController {

    private final FlowEngine flowEngine;

    public FlowController(FlowEngine flowEngine) {
        this.flowEngine = flowEngine;
    }

    @GetMapping("/matrix")
    @PreAuthorize("hasAuthority('config:read')")
    public ApiResponse<List<Map<String, Object>>> matrix(@RequestParam(required = false) String module) {
        return ApiResponse.ok(flowEngine.matrix(module));
    }

    @PostMapping("/reload")
    @PreAuthorize("hasAuthority('config:manage')")
    @Audit(module = "flow", action = "FLOW_RELOAD", target = "flow_config", idParam = -2)
    public ApiResponse<Map<String, Object>> reload() {
        flowEngine.reload();
        return ApiResponse.ok(Map.of("reloaded", true));
    }
}

package com.pms.controller;

import com.pms.common.ApiResponse;
import com.pms.dto.response.ConsistencyCheckResponse;
import com.pms.security.DataScope;
import com.pms.service.ConsistencyCheckService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 只读数据一致性巡检（仅超管/审计权限），不修改任何业务数据。 */
@DataScope
@RestController
@RequestMapping("/api/admin/consistency-check")
public class ConsistencyCheckController {

    private final ConsistencyCheckService service;

    public ConsistencyCheckController(ConsistencyCheckService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('system:audit')")
    public ApiResponse<ConsistencyCheckResponse> check() {
        return ApiResponse.ok(service.run());
    }
}

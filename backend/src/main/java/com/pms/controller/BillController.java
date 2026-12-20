package com.pms.controller;

import com.pms.security.DataScope;
import com.pms.common.ApiResponse;
import com.pms.dto.response.BillResponse;
import com.pms.service.BillService;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 住户账单接口。 */
@DataScope
@RestController
@RequestMapping("/api/bills")
public class BillController {

    private final BillService billService;

    public BillController(BillService billService) {
        this.billService = billService;
    }

    /** 我的账单列表，可按状态过滤。 */
    @GetMapping("/my")
    @PreAuthorize("hasAuthority('bill:read') or hasAuthority('bill:read_all')")
    public ApiResponse<List<BillResponse>> myBills(@RequestParam(required = false) String status) {
        return ApiResponse.ok(billService.myBills(status));
    }

    /** 账单详情。 */
    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('bill:read') or hasAuthority('bill:read_all')")
    public ApiResponse<BillResponse> detail(@PathVariable Long id) {
        return ApiResponse.ok(billService.detail(id));
    }
}
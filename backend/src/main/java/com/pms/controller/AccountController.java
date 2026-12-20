package com.pms.controller;

import com.pms.security.DataScope;
import com.pms.common.ApiResponse;
import com.pms.service.AccountBalanceService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 管理端账户余额：开户、充值、余额抵扣账单、退款、流水查询。 */
@DataScope
@RestController
@RequestMapping("/api/admin/accounts")
public class AccountController {

    private final AccountBalanceService service;

    public AccountController(AccountBalanceService service) {
        this.service = service;
    }

    public record CreateRequest(Long houseId, Long ownerId, Long projectId) {
    }

    public record RechargeRequest(@NotNull @Min(1) Long amountFen) {
    }

    public record DeductRequest(@NotNull Long billId, @Min(1) Long amountFen) {
    }

    public record RefundRequest(@NotNull @Min(1) Long amountFen, @Size(max = 200) String remark) {
    }

    @GetMapping
    @PreAuthorize("hasAuthority('account:read')")
    public ApiResponse<Map<String, Object>> accounts(@RequestParam(required = false) Long projectId,
                                                     @RequestParam(required = false) String keyword,
                                                     @RequestParam(defaultValue = "1") int page,
                                                     @RequestParam(defaultValue = "10") int pageSize) {
        return ApiResponse.ok(service.page(projectId, keyword, page, pageSize));
    }

    @GetMapping("/flows")
    @PreAuthorize("hasAuthority('account:read')")
    public ApiResponse<Map<String, Object>> flows(@RequestParam(required = false) Long projectId,
                                                  @RequestParam(required = false) Long accountId,
                                                  @RequestParam(required = false) Long billId,
                                                  @RequestParam(required = false) Long paymentId,
                                                  @RequestParam(defaultValue = "1") int page,
                                                  @RequestParam(defaultValue = "20") int pageSize) {
        return ApiResponse.ok(service.flows(accountId, billId, paymentId, projectId, page, pageSize));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('account:read')")
    public ApiResponse<Map<String, Object>> detail(@PathVariable Long id) {
        return ApiResponse.ok(service.detail(id));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('account:manage')")
    public ApiResponse<Map<String, Object>> create(@RequestBody CreateRequest request) {
        return ApiResponse.ok(service.create(request.houseId(), request.ownerId(), request.projectId()));
    }

    /** 充值：生成 payment 记录（走 fee_item + bill 链路），余额增加并写 RECHARGE 流水。 */
    @PostMapping("/{id}/recharge")
    @PreAuthorize("hasAuthority('account:manage')")
    public ApiResponse<Map<String, Object>> recharge(@PathVariable Long id,
                                                     @Valid @RequestBody RechargeRequest request) {
        return ApiResponse.ok(service.recharge(id, request.amountFen()));
    }

    /** 余额抵扣账单：事务内锁账户与账单，余额/账单状态/流水/payment 同步。amountFen 为空则自动抵扣至账单结清或余额用尽。 */
    @PostMapping("/{id}/deduct")
    @PreAuthorize("hasAuthority('account:manage')")
    public ApiResponse<Map<String, Object>> deduct(@PathVariable Long id, @Valid @RequestBody DeductRequest request) {
        return ApiResponse.ok(service.deduct(id, request.billId(), request.amountFen()));
    }

    /** 退款：生成 REFUNDED 支付流水并减少余额。 */
    @PostMapping("/{id}/refund")
    @PreAuthorize("hasAuthority('account:manage')")
    public ApiResponse<Map<String, Object>> refund(@PathVariable Long id, @Valid @RequestBody RefundRequest request) {
        return ApiResponse.ok(service.refund(id, request.amountFen(), request.remark()));
    }

    @GetMapping("/{id}/flows")
    @PreAuthorize("hasAuthority('account:read')")
    public ApiResponse<Map<String, Object>> accountFlows(@PathVariable Long id,
                                                         @RequestParam(defaultValue = "1") int page,
                                                         @RequestParam(defaultValue = "20") int pageSize) {
        service.detail(id);
        return ApiResponse.ok(service.flows(id, null, null, null, page, pageSize));
    }
}

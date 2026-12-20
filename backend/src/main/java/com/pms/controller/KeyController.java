package com.pms.controller;

import com.pms.security.DataScope;
import com.pms.audit.Audit;
import com.pms.common.ApiResponse;
import com.pms.service.KeyService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 管理端钥匙管理接口：登记、借出、归还、按房屋查询、逾期提醒。 */
@DataScope
@RestController
@RequestMapping("/api/admin/keys")
public class KeyController {

    private final KeyService service;

    public KeyController(KeyService service) {
        this.service = service;
    }

    public record KeyRequest(@NotNull Long houseId,
                             @NotBlank String keyType,
                             @NotNull @Min(1) Integer quantity,
                             @Size(max = 50) String keeper) {
    }

    public record UpdateRequest(@NotBlank String keyType,
                                @NotNull @Min(1) Integer quantity,
                                @Size(max = 50) String keeper) {
    }

    public record BorrowRequest(@NotBlank @Size(max = 50) String borrower,
                                @Min(1) Integer quantity,
                                LocalDateTime dueAt) {
    }

    public record ReturnRequest(@Min(1) Integer quantity) {
    }

    @GetMapping("/records")
    @PreAuthorize("hasAuthority('key:read')")
    public ApiResponse<Map<String, Object>> records(@RequestParam(required = false) Long projectId,
                                                    @RequestParam(required = false) Long houseId,
                                                    @RequestParam(required = false) String status,
                                                    @RequestParam(required = false) String keyword,
                                                    @RequestParam(defaultValue = "1") int page,
                                                    @RequestParam(defaultValue = "10") int pageSize) {
        return ApiResponse.ok(service.page(projectId, houseId, status, keyword, page, pageSize));
    }

    @GetMapping("/records/overdue")
    @PreAuthorize("hasAuthority('key:read')")
    public ApiResponse<List<Map<String, Object>>> overdue() {
        return ApiResponse.ok(service.overdue());
    }

    @GetMapping("/records/{id}")
    @PreAuthorize("hasAuthority('key:read')")
    public ApiResponse<Map<String, Object>> detail(@PathVariable Long id) {
        return ApiResponse.ok(service.detail(id));
    }

    @PostMapping("/records")
    @PreAuthorize("hasAuthority('key:manage')")
    public ApiResponse<Map<String, Object>> register(@Valid @RequestBody KeyRequest request) {
        return ApiResponse.ok(service.register(request.houseId(), request.keyType(), request.quantity(),
                request.keeper()));
    }

    @PutMapping("/records/{id}")
    @PreAuthorize("hasAuthority('key:manage')")
    public ApiResponse<Map<String, Object>> update(@PathVariable Long id, @Valid @RequestBody UpdateRequest request) {
        return ApiResponse.ok(service.update(id, request.keyType(), request.quantity(), request.keeper()));
    }

    @DeleteMapping("/records/{id}")
    @PreAuthorize("hasAuthority('key:manage')")
    public ApiResponse<Map<String, Object>> delete(@PathVariable Long id) {
        service.delete(id);
        return ApiResponse.ok(Map.of("deleted", true));
    }

    /** 借出：校验当前可用数量 > 0。 */
    @PostMapping("/records/{id}/borrow")
    @PreAuthorize("hasAuthority('key:manage')")
    public ApiResponse<Map<String, Object>> borrow(@PathVariable Long id, @Valid @RequestBody BorrowRequest request) {
        return ApiResponse.ok(service.borrow(id, request.borrower(), request.quantity(), request.dueAt()));
    }

    /** 归还：状态回写；数量不传默认归还全部未还。 */
    @PostMapping("/records/{id}/return")
    @PreAuthorize("hasAuthority('key:manage')")
    public ApiResponse<Map<String, Object>> returnKey(@PathVariable Long id,
                                                      @RequestBody(required = false) ReturnRequest request) {
        return ApiResponse.ok(service.returnKey(id, request == null ? null : request.quantity()));
    }

    /** 手动触发逾期提醒（定时任务同逻辑）。 */
    @PostMapping("/records/overdue-check")
    @PreAuthorize("hasAuthority('key:manage')")
    @Audit(module = "key", action = "KEY_OVERDUE_CHECK", target = "key_record", idParam = -2)
    public ApiResponse<Map<String, Object>> overdueCheck() {
        return ApiResponse.ok(service.runOverdueCheck());
    }
}

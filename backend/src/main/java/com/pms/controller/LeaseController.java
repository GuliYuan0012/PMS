package com.pms.controller;

import com.pms.security.DataScope;
import com.pms.audit.Audit;
import com.pms.common.ApiResponse;
import com.pms.service.LeaseService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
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

/** 管理端租赁合同接口。 */
@DataScope
@RestController
@RequestMapping("/api/admin/lease")
public class LeaseController {

    private final LeaseService service;

    public LeaseController(LeaseService service) {
        this.service = service;
    }

    public record ContractRequest(@NotBlank @Size(max = 50) String lessorName,
                                  @NotNull Long houseId,
                                  @NotNull Long lesseeResidentId,
                                  @NotNull LocalDate startDate,
                                  @NotNull LocalDate endDate,
                                  @NotNull Long rentFen,
                                  Long depositFen,
                                  String payCycle,
                                  List<String> attachments) {
    }

    @GetMapping("/contracts")
    @PreAuthorize("hasAuthority('lease:read')")
    public ApiResponse<Map<String, Object>> contracts(@RequestParam(required = false) Long projectId,
                                                      @RequestParam(required = false) Long houseId,
                                                      @RequestParam(required = false) Long lesseeResidentId,
                                                      @RequestParam(required = false) String status,
                                                      @RequestParam(required = false) String keyword,
                                                      @RequestParam(defaultValue = "1") int page,
                                                      @RequestParam(defaultValue = "10") int pageSize) {
        return ApiResponse.ok(service.page(projectId, houseId, lesseeResidentId, status, keyword, page, pageSize));
    }

    @GetMapping("/contracts/expiring")
    @PreAuthorize("hasAuthority('lease:read')")
    public ApiResponse<List<Map<String, Object>>> expiring(@RequestParam(required = false) Integer days) {
        return ApiResponse.ok(service.expiring(days));
    }

    @GetMapping("/contracts/{id}")
    @PreAuthorize("hasAuthority('lease:read')")
    public ApiResponse<Map<String, Object>> detail(@PathVariable Long id) {
        return ApiResponse.ok(service.detail(id));
    }

    @PostMapping("/contracts")
    @PreAuthorize("hasAuthority('lease:manage')")
    public ApiResponse<Map<String, Object>> create(@Valid @RequestBody ContractRequest request) {
        return ApiResponse.ok(service.create(request.lessorName(), request.houseId(), request.lesseeResidentId(),
                request.startDate(), request.endDate(), request.rentFen(), request.depositFen(),
                request.payCycle(), request.attachments()));
    }

    @PutMapping("/contracts/{id}")
    @PreAuthorize("hasAuthority('lease:manage')")
    public ApiResponse<Map<String, Object>> update(@PathVariable Long id,
                                                   @Valid @RequestBody ContractRequest request) {
        return ApiResponse.ok(service.update(id, request.lessorName(), request.lesseeResidentId(),
                request.startDate(), request.endDate(), request.rentFen(), request.depositFen(),
                request.payCycle(), request.attachments()));
    }

    @PostMapping("/contracts/{id}/terminate")
    @PreAuthorize("hasAuthority('lease:manage')")
    public ApiResponse<Map<String, Object>> terminate(@PathVariable Long id) {
        return ApiResponse.ok(service.terminate(id));
    }

    @PostMapping("/contracts/{id}/generate-bills")
    @PreAuthorize("hasAuthority('lease:manage')")
    public ApiResponse<Map<String, Object>> generateBills(@PathVariable Long id) {
        return ApiResponse.ok(service.generateBills(id));
    }

    @PostMapping("/contracts/expiry-check")
    @PreAuthorize("hasAuthority('lease:manage')")
    @Audit(module = "lease", action = "LEASE_EXPIRY_CHECK", target = "lease_contract", idParam = -2)
    public ApiResponse<Map<String, Object>> expiryCheck() {
        return ApiResponse.ok(service.runExpiryCheck());
    }

    @DeleteMapping("/contracts/{id}")
    @PreAuthorize("hasAuthority('lease:manage')")
    public ApiResponse<Map<String, Object>> delete(@PathVariable Long id) {
        service.delete(id);
        return ApiResponse.ok(Map.of("deleted", true));
    }
}

package com.pms.controller;

import com.pms.security.DataScope;
import com.pms.common.ApiResponse;
import com.pms.security.OwnershipChecker;
import com.pms.service.ConfigService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 管理端系统配置：查看、新增、修改（敏感值加密存储，修改写审计）。 */
@DataScope
@RestController
@RequestMapping("/api/admin/configs")
public class ConfigController {

    private final ConfigService configService;
    private final OwnershipChecker ownershipChecker;

    public ConfigController(ConfigService configService, OwnershipChecker ownershipChecker) {
        this.configService = configService;
        this.ownershipChecker = ownershipChecker;
    }

    public record CreateRequest(@NotBlank @Pattern(regexp = "[a-zA-Z][a-zA-Z0-9._-]{1,99}") String configKey,
                                @NotBlank @Size(max = 1000) String configValue,
                                @Size(max = 200) String description,
                                Boolean encrypted,
                                @Size(max = 50) String configGroup) {
    }

    public record UpdateRequest(@Size(max = 1000) String configValue,
                                @Size(max = 200) String description,
                                Boolean encrypted,
                                @Size(max = 50) String configGroup) {
    }

    @GetMapping
    @PreAuthorize("hasAuthority('config:read')")
    public ApiResponse<List<Map<String, Object>>> list() {
        return ApiResponse.ok(configService.listForAdmin());
    }

    @PostMapping
    @PreAuthorize("hasAuthority('config:manage')")
    public ApiResponse<Map<String, Object>> create(@Valid @RequestBody CreateRequest request) {
        return ApiResponse.ok(configService.create(request.configKey(), request.configValue(), request.description(),
                request.encrypted(), request.configGroup(), ownershipChecker.currentUserId()));
    }

    @PutMapping("/{key}")
    @PreAuthorize("hasAuthority('config:manage')")
    public ApiResponse<Map<String, Object>> update(@PathVariable String key,
                                                   @Valid @RequestBody UpdateRequest request) {
        return ApiResponse.ok(configService.update(key, request.configValue(), request.description(),
                request.encrypted(), request.configGroup(), ownershipChecker.currentUserId()));
    }
}

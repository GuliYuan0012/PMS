package com.pms.service;

import com.pms.common.BizException;
import com.pms.common.ErrorCode;
import com.pms.security.OwnershipChecker;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 权限配置（角色 ↔ 权限点矩阵）。 */
@Service
public class PermissionAdminService {

    private static final List<String> ROLES = List.of("RESIDENT", "STAFF", "ADMIN");

    private final JdbcTemplate jdbc;
    private final OwnershipChecker ownershipChecker;
    private final AuditLogService auditLogService;

    public PermissionAdminService(JdbcTemplate jdbc,
                                  OwnershipChecker ownershipChecker,
                                  AuditLogService auditLogService) {
        this.jdbc = jdbc;
        this.ownershipChecker = ownershipChecker;
        this.auditLogService = auditLogService;
    }

    /** 权限点清单 + 各角色已授予的编码。 */
    @Transactional(readOnly = true)
    public Map<String, Object> matrix() {
        List<Map<String, Object>> perms = jdbc.queryForList(
                "SELECT code, module, action, description FROM permissions ORDER BY module, code");
        Map<String, List<String>> granted = new LinkedHashMap<>();
        for (String role : ROLES) {
            granted.put(role, jdbc.queryForList(
                    "SELECT permission_code FROM role_permissions WHERE role = ? ORDER BY permission_code",
                    String.class, role));
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("roles", ROLES);
        result.put("permissions", perms);
        result.put("granted", granted);
        return result;
    }

    /** 整体覆盖某角色的权限集合。 */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, List<String>> updateRole(String role, List<String> codes) {
        if (!ROLES.contains(role)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "角色只能是 RESIDENT / STAFF / ADMIN");
        }
        List<String> target = codes == null ? List.of() : new ArrayList<>(new java.util.LinkedHashSet<>(codes));

        Set<String> valid = new java.util.HashSet<>(jdbc.queryForList(
                "SELECT code FROM permissions", String.class));
        for (String code : target) {
            if (!valid.contains(code)) {
                throw new BizException(ErrorCode.PARAM_INVALID, "不存在的权限点：" + code);
            }
        }

        jdbc.update("DELETE FROM role_permissions WHERE role = ?", role);
        for (String code : target) {
            jdbc.update("INSERT INTO role_permissions (role, permission_code) VALUES (?, ?)", role, code);
        }
        auditLogService.record(ownershipChecker.currentUserId(), "PERMISSION_UPDATE",
                "role:" + role, "count=" + target.size());
        return Map.of(role, target);
    }
}
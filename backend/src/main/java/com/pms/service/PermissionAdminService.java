package com.pms.service;

import com.pms.audit.Audit;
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
    private final ConfigService configService;

    public PermissionAdminService(JdbcTemplate jdbc,
                                  OwnershipChecker ownershipChecker,
                                  AuditLogService auditLogService,
                                  ConfigService configService) {
        this.jdbc = jdbc;
        this.ownershipChecker = ownershipChecker;
        this.auditLogService = auditLogService;
        this.configService = configService;
    }

    /** 权限点清单 + 各角色已授予的编码。 */
    @Transactional(readOnly = true)
    public Map<String, Object> matrix() {
        List<Map<String, Object>> perms = jdbc.queryForList(
                "SELECT code, module, action, description FROM permissions ORDER BY module, code");
        List<Map<String, Object>> aliases = jdbc.queryForList(
                "SELECT alias_code, canonical_code, note FROM permission_alias ORDER BY alias_code");
        Map<String, List<String>> granted = new LinkedHashMap<>();
        Map<String, List<String>> effectiveGranted = new LinkedHashMap<>();
        for (String role : ROLES) {
            List<String> codes = jdbc.queryForList(
                    "SELECT permission_code FROM role_permissions WHERE role = ? ORDER BY permission_code",
                    String.class, role);
            granted.put(role, codes);
            effectiveGranted.put(role, expandAliases(codes, aliases));
        }
        boolean adminFiltered = configService.getBoolean("security.datascope.admin-filtered", false);
        Map<String, Object> dataScope = new LinkedHashMap<>();
        dataScope.put("configKey", "security.datascope.admin-filtered");
        dataScope.put("adminFiltered", adminFiltered);
        dataScope.put("staffScope", "OWN_PROJECT");
        dataScope.put("residentScope", "OWN_DATA");
        dataScope.put("adminScope", adminFiltered ? "OWN_PROJECT_IF_BOUND" : "ALL");

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("roles", ROLES);
        result.put("permissions", perms);
        result.put("granted", granted);
        result.put("aliases", aliases);
        result.put("effectiveGranted", effectiveGranted);
        result.put("dataScope", dataScope);
        return result;
    }

    /** 生效权限集合：按 alias <-> canonical 双向展开（与鉴权时 RolePermissionRepository 保持一致）。 */
    private List<String> expandAliases(List<String> codes, List<Map<String, Object>> aliases) {
        java.util.Set<String> out = new java.util.LinkedHashSet<>(codes);
        for (String code : codes) {
            for (Map<String, Object> a : aliases) {
                String alias = String.valueOf(a.get("alias_code"));
                String canonical = String.valueOf(a.get("canonical_code"));
                if (alias.equals(code)) {
                    out.add(canonical);
                }
                if (canonical.equals(code)) {
                    out.add(alias);
                }
            }
        }
        return new ArrayList<>(out);
    }

    /** 整体覆盖某角色的权限集合。 */
    @Transactional(rollbackFor = Exception.class)
    @Audit(module = "permission", action = "PERMISSION_UPDATE", target = "role")
    public Map<String, List<String>> updateRole(String role, List<String> codes) {
        if (!ROLES.contains(role)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "角色只能是 RESIDENT / STAFF / ADMIN");
        }
        List<Map<String, Object>> aliases = jdbc.queryForList(
                "SELECT alias_code, canonical_code FROM permission_alias");
        java.util.Map<String, String> aliasMap = new java.util.HashMap<>();
        for (Map<String, Object> a : aliases) {
            aliasMap.put(String.valueOf(a.get("alias_code")), String.valueOf(a.get("canonical_code")));
        }
        Set<String> valid = new java.util.HashSet<>(jdbc.queryForList("SELECT code FROM permissions", String.class));
        java.util.Set<String> normalized = new java.util.LinkedHashSet<>();
        for (String code : codes == null ? List.<String>of() : codes) {
            // 合并兼容：提交旧 alias code 时归一到规范 code（旧权限点本身仍保留在 permissions 中）
            String targetCode = aliasMap.getOrDefault(code, code);
            if (!valid.contains(targetCode)) {
                throw new BizException(ErrorCode.PARAM_INVALID, "不存在的权限点：" + code);
            }
            normalized.add(targetCode);
        }
        List<String> target = new ArrayList<>(normalized);
        jdbc.update("DELETE FROM role_permissions WHERE role = ?", role);
        for (String code : target) {
            jdbc.update("INSERT INTO role_permissions (role, permission_code) VALUES (?, ?)", role, code);
        }
        return Map.of(role, target);
    }
}

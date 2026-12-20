package com.pms.repository;

import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * 角色权限只读查询。
 *
 * <p>权限数据在 permissions / role_permissions 两张表中（V2 迁移），
 * 但没有对应实体，因此直接用 JdbcTemplate；本类只负责读取，不做业务判断。
 */
@Repository
public class RolePermissionRepository {

    private final JdbcTemplate jdbc;

    public RolePermissionRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * 按角色取生效权限点编码：已授权编码 + 合并兼容映射双向展开
     * （旧 alias code 自动补规范 canonical code，规范 code 自动补旧 alias code，保证旧 @PreAuthorize 继续生效）。
     */
    public List<String> findCodesByRole(String role) {
        return jdbc.queryForList(
                "SELECT DISTINCT c FROM ("
                        + " SELECT permission_code AS c FROM role_permissions WHERE role = ?"
                        + " UNION SELECT pa.canonical_code FROM role_permissions rp"
                        + "   JOIN permission_alias pa ON pa.alias_code = rp.permission_code WHERE rp.role = ?"
                        + " UNION SELECT pa.alias_code FROM role_permissions rp"
                        + "   JOIN permission_alias pa ON pa.canonical_code = rp.permission_code WHERE rp.role = ?"
                        + ") t ORDER BY c",
                String.class, role, role, role);
    }
}
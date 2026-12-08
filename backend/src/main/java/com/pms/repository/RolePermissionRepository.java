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

    /** 按角色取权限点编码列表。 */
    public List<String> findCodesByRole(String role) {
        return jdbc.queryForList(
                "SELECT permission_code FROM role_permissions WHERE role = ? ORDER BY permission_code",
                String.class, role);
    }
}
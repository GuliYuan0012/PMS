-- ============================================================
-- V11__role_assign.sql  新增权限点：配置角色权限（仅超管）
-- ============================================================

INSERT IGNORE INTO permissions (code, module, action, description) VALUES
    ('role:assign', 'role', 'assign', '配置角色权限');

INSERT IGNORE INTO role_permissions (role, permission_code) VALUES
    ('ADMIN', 'role:assign');
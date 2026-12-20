-- ============================================================
-- V40__admin_operation_permissions.sql
-- 超管（ADMIN）复用员工端的工单/账单运营权限点，使「超管看全部」菜单可实际使用。
-- 不新增权限点、不删除既有角色权限；仅补充 ADMIN 对既有权限点的授权。
-- ============================================================

INSERT IGNORE INTO role_permissions (role, permission_code) VALUES
    ('ADMIN', 'order:pool'),
    ('ADMIN', 'order:assign'),
    ('ADMIN', 'order:invalidate'),
    ('ADMIN', 'bill:read_all'),
    ('ADMIN', 'bill:generate'),
    ('ADMIN', 'bill:collect');

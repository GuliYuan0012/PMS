-- ============================================================
-- V17__dashboard.sql  看板权限（超管 / 物业经理）
-- ============================================================

INSERT IGNORE INTO permissions (code, module, action, description) VALUES
    ('dashboard:read', 'dashboard', 'read', '查看经营看板');

INSERT IGNORE INTO role_permissions (role, permission_code) VALUES
    ('ADMIN', 'dashboard:read'),
    ('STAFF', 'dashboard:read');
-- ============================================================
-- V12__basic_data_perms.sql  基础数据页所需权限补齐
-- 背景：ADMIN 缺少 house:read / resident:* / fee:manage，页面 403
-- ============================================================

INSERT IGNORE INTO role_permissions (role, permission_code) VALUES
    ('ADMIN', 'house:read'),
    ('ADMIN', 'resident:read'),
    ('ADMIN', 'resident:manage'),
    ('ADMIN', 'fee:manage');
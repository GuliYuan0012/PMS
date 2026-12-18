-- ============================================================
-- V19__staff_house_read.sql  物业员工需要查看本小区房屋列表（基础数据 / 房产结构）
-- ============================================================

INSERT IGNORE INTO role_permissions (role, permission_code) VALUES
    ('STAFF', 'house:read');
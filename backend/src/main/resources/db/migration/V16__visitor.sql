-- ============================================================
-- V16__visitor.sql  访客预约：权限补齐 + 重复预约校验索引
-- 说明：pass_code 唯一索引（uk_visitor_pass）V1 已建，本次不重复创建
-- ============================================================

-- 住户可以发起预约、查看自己的访客记录
INSERT IGNORE INTO role_permissions (role, permission_code) VALUES
    ('RESIDENT', 'visitor:register'),
    ('RESIDENT', 'visitor:read'),
    ('ADMIN', 'visitor:register'),
    ('ADMIN', 'visitor:read'),
    ('ADMIN', 'visitor:verify');

-- 同一房屋 + 同一访客手机号 + 同一到访时间 的重复预约查询索引
ALTER TABLE visitor ADD KEY idx_visitor_dup (house_id, visitor_phone, visit_at);
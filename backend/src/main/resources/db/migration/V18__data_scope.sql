-- ============================================================
-- V18__data_scope.sql  数据范围（物业员工按小区隔离）+ 权限映射兜底
-- ============================================================

-- 1) 员工所属小区（用于查询层按小区过滤；ADMIN 始终看全部）
ALTER TABLE sys_user ADD COLUMN project_id BIGINT NULL COMMENT '所属小区 project.id（员工数据范围）';
ALTER TABLE sys_user ADD KEY idx_user_project (project_id);

-- 2) 既有员工先归属到默认小区（示例小区 id=1），后续可在用户管理里调整
UPDATE sys_user SET project_id = 1 WHERE user_type = 'STAFF' AND project_id IS NULL;

-- 3) 通知/访客/看板权限点已在 V15~V17 补入，这里做一次幂等兜底，
--    保证从更早版本升级上来的库也有完整映射（不改任何已有 code）
INSERT IGNORE INTO permissions (code, module, action, description) VALUES
    ('notice:read',      'notice',    'read',     '查看公告'),
    ('notice:publish',   'notice',    'publish',  '发布公告'),
    ('visitor:register', 'visitor',   'register', '登记访客'),
    ('visitor:read',     'visitor',   'read',     '查看访客'),
    ('visitor:verify',   'visitor',   'verify',   '审核与核验访客'),
    ('dashboard:read',   'dashboard', 'read',     '查看经营看板');

INSERT IGNORE INTO role_permissions (role, permission_code) VALUES
    ('RESIDENT', 'notice:read'),
    ('RESIDENT', 'visitor:register'),
    ('RESIDENT', 'visitor:read'),
    ('STAFF', 'notice:read'),
    ('STAFF', 'notice:publish'),
    ('STAFF', 'visitor:register'),
    ('STAFF', 'visitor:read'),
    ('STAFF', 'visitor:verify'),
    ('STAFF', 'dashboard:read'),
    ('ADMIN', 'notice:read'),
    ('ADMIN', 'notice:publish'),
    ('ADMIN', 'visitor:register'),
    ('ADMIN', 'visitor:read'),
    ('ADMIN', 'visitor:verify'),
    ('ADMIN', 'dashboard:read');
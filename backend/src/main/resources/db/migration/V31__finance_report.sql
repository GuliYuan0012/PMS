-- ============================================================
-- V31__finance_report.sql  财务报表聚合索引 + 权限
-- ============================================================

-- 账单按账期聚合（账期范围 + 小区/收费项目维度）
ALTER TABLE bill ADD KEY idx_bill_period_project (period, house_id, fee_item_id);

-- 支付按渠道/状态统计
ALTER TABLE payment ADD KEY idx_payment_channel_status (channel, status);

INSERT IGNORE INTO permissions (code, module, action, description) VALUES
    ('finance:read',   'finance', 'read',   '查看财务报表'),
    ('finance:export', 'finance', 'export', '导出财务报表');

INSERT IGNORE INTO role_permissions (role, permission_code) VALUES
    ('STAFF', 'finance:read'), ('STAFF', 'finance:export'),
    ('ADMIN', 'finance:read'), ('ADMIN', 'finance:export');
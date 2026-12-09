-- ============================================================
-- V10__review_moderate.sql  举报裁定权限收紧
-- 背景：原用 review:read，任意员工都能裁定"成立"并直接改卖家分数
-- ============================================================

INSERT IGNORE INTO permissions (code, module, action, description) VALUES
    ('review:moderate', 'review', 'moderate', '裁定评价举报');

INSERT IGNORE INTO role_permissions (role, permission_code) VALUES
    ('ADMIN', 'review:moderate');
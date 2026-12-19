-- ============================================================
-- V35__attachment_biz_key.sql  附件业务类型补充 KEY（钥匙）；业务表结构不变
-- ============================================================

ALTER TABLE attachment DROP CHECK ck_attachment_biz_type;
ALTER TABLE attachment ADD CONSTRAINT ck_attachment_biz_type CHECK (biz_type IN
    ('REPAIR_ORDER', 'NOTICE', 'INSPECTION', 'RENOVATION', 'LEASE', 'INCIDENT', 'ACCEPTANCE', 'KEY', 'OTHER'));

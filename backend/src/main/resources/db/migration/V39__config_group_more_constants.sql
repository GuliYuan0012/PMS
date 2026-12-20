-- ============================================================
-- V39__config_group_more_constants.sql
-- 1) sys_config 增加分组列（管理端分组展示）
-- 2) 为已有配置归组；继续迁移剩余硬编码业务常量
-- ============================================================

ALTER TABLE sys_config
    ADD COLUMN config_group VARCHAR(50) NOT NULL DEFAULT '通用'
    COMMENT '配置分组（管理端分组展示）' AFTER config_key;

-- 已有配置归组
UPDATE sys_config SET config_group = '登录与安全'
 WHERE config_key IN ('security.login.max-failures', 'security.login.lock-minutes', 'security.datascope.admin-filtered');
UPDATE sys_config SET config_group = '支付' WHERE config_key = 'payment.expire-hours';
UPDATE sys_config SET config_group = '访客管理'
 WHERE config_key IN ('visitor.expire-hours', 'visitor.slot-minutes');
UPDATE sys_config SET config_group = '上传与附件'
 WHERE config_key IN ('upload.max-size-bytes', 'attachment.orphan-hours', 'attachment.purge-days');
UPDATE sys_config SET config_group = '租赁合同' WHERE config_key = 'lease.expiry-remind-days';
UPDATE sys_config SET config_group = '安全与密钥' WHERE config_key = 'demo.secret';

-- 继续迁移的硬编码业务常量（默认值与代码兜底一致）
INSERT IGNORE INTO sys_config (config_key, config_value, description, config_group, encrypted) VALUES
    ('key.borrow-default-days',        '3',    '钥匙借出未指定归还日期时的默认借出天数', '钥匙管理', 0),
    ('visitor.slot-minutes',           '60',   '访客重复预约判定时间窗（分钟，同一手机号/同一房屋/同一时间段）', '访客管理', 0),
    ('order.list-max-scan',            '1000', '住户工单列表最多扫描条数（防止结果集过大）', '工单', 0),
    ('notification.title-max-length',  '100',  '站内通知标题最大长度（超出截断）', '通知', 0),
    ('notification.content-max-length','500',  '站内通知内容最大长度（超出截断）', '通知', 0);

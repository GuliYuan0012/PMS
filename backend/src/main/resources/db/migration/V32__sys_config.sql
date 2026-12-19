-- ============================================================
-- V32__sys_config.sql  系统配置表 + 默认配置 + 管理权限
-- ============================================================

CREATE TABLE sys_config (
    id           BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
    config_key   VARCHAR(100)  NOT NULL COMMENT '配置键（唯一）',
    config_value VARCHAR(1000) NOT NULL COMMENT '配置值；encrypted=1 时存 AES-GCM 密文（ENC:iv:cipher 的 Base64）',
    description  VARCHAR(200)  DEFAULT NULL COMMENT '说明',
    encrypted    TINYINT(1)    NOT NULL DEFAULT 0 COMMENT '是否加密存储',
    updated_by   BIGINT        DEFAULT NULL COMMENT '最后修改人 sys_user.id',
    created_at   DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at   DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_config_key (config_key)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '系统配置（key/value）';

-- 默认值（与代码里的兜底默认一致）：锁定时长、超时小时数、上传大小、租赁提醒天数
INSERT IGNORE INTO sys_config (config_key, config_value, description, encrypted) VALUES
    ('security.login.max-failures', '5',       '登录连续失败次数上限（达到后锁定账号）', 0),
    ('security.login.lock-minutes', '10',      '登录锁定时长（分钟）', 0),
    ('payment.expire-hours',       '48',      '待确认支付流水超时自动取消（小时）', 0),
    ('visitor.expire-hours',       '2',       '访客预约过期宽限（小时）', 0),
    ('upload.max-size-bytes',      '2097152', '单张图片上传大小上限（字节，默认 2MB）', 0),
    ('lease.expiry-remind-days',   '30',      '租赁合同到期前提醒天数', 0);

INSERT IGNORE INTO permissions (code, module, action, description) VALUES
    ('config:read',   'config', 'read',   '查看系统配置'),
    ('config:manage', 'config', 'manage', '修改系统配置');

INSERT IGNORE INTO role_permissions (role, permission_code) VALUES
    ('ADMIN', 'config:read'), ('ADMIN', 'config:manage');

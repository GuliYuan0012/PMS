-- ============================================================
-- V8__ranking_admin.sql  排名配置管理：审计日志 + 五维权重 + 权限点
-- ============================================================

-- 1) 审计日志（本次要求写入 audit_logs）
CREATE TABLE audit_logs (
    id          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    actor_id    BIGINT       NOT NULL COMMENT '操作人 sys_user.id',
    action      VARCHAR(50)  NOT NULL COMMENT '动作，如 RANKING_CONFIG_UPDATE',
    target      VARCHAR(100) NULL COMMENT '操作对象',
    detail_json JSON         NULL COMMENT '变更明细',
    created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_audit_actor_time (actor_id, created_at),
    KEY idx_audit_action (action)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '审计日志';

-- 2) 五维权重（和必须为 1，由接口校验）
INSERT IGNORE INTO ranking_config (config_key, config_value) VALUES
    ('weight.dim.rating',     '0.3'),
    ('weight.dim.sample',     '0.2'),
    ('weight.dim.completion', '0.2'),
    ('weight.dim.speed',      '0.15'),
    ('weight.dim.reputation', '0.15'),
    ('speed.target_hours',    '72');

-- 3) 权限点：查看（管理员+超管）、修改（仅超管）
INSERT IGNORE INTO permissions (code, module, action, description) VALUES
    ('ranking:read',   'ranking', 'read',   '查看排名配置'),
    ('ranking:config', 'ranking', 'config', '修改排名配置');

INSERT IGNORE INTO role_permissions (role, permission_code) VALUES
    ('STAFF', 'ranking:read'),
    ('ADMIN', 'ranking:read'),
    ('ADMIN', 'ranking:config');

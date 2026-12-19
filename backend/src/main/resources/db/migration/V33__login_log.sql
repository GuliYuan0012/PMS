-- ============================================================
-- V33__login_log.sql  登录日志（成功/失败/锁定）+ 查询权限
-- ============================================================

CREATE TABLE login_log (
    id         BIGINT       NOT NULL AUTO_INCREMENT COMMENT '日志ID',
    user_id    BIGINT       DEFAULT NULL COMMENT '用户 sys_user.id（账号不存在时为空）',
    phone      VARCHAR(20)  DEFAULT NULL COMMENT '登录手机号（用户名）',
    ip         VARCHAR(64)  DEFAULT NULL COMMENT '客户端IP（可信代理场景取 X-Forwarded-For）',
    user_agent VARCHAR(500) DEFAULT NULL COMMENT 'User-Agent',
    result     VARCHAR(10)  NOT NULL COMMENT 'SUCCESS 成功 / FAIL 失败 / LOCKED 锁定',
    reason     VARCHAR(200) DEFAULT NULL COMMENT '结果说明（如 密码错误/账号锁定中）',
    created_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '时间',
    PRIMARY KEY (id),
    KEY idx_login_user (user_id, created_at),
    KEY idx_login_phone (phone, created_at),
    KEY idx_login_result (result, created_at),
    KEY idx_login_time (created_at),
    CONSTRAINT ck_login_result CHECK (result IN ('SUCCESS', 'FAIL', 'LOCKED'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '登录日志（不记录密码）';

INSERT IGNORE INTO permissions (code, module, action, description) VALUES
    ('loginlog:read',   'loginlog', 'read',   '查看登录日志'),
    ('loginlog:export', 'loginlog', 'export', '导出登录日志');

INSERT IGNORE INTO role_permissions (role, permission_code) VALUES
    ('ADMIN', 'loginlog:read'), ('ADMIN', 'loginlog:export');

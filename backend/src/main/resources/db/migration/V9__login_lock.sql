-- ============================================================
-- V9__login_lock.sql  登录失败锁定
-- ============================================================

ALTER TABLE sys_user
    ADD COLUMN failed_attempts INT NOT NULL DEFAULT 0 COMMENT '连续登录失败次数',
    ADD COLUMN locked_until  DATETIME NULL COMMENT '锁定截止时间';

INSERT IGNORE INTO ranking_config (config_key, config_value) VALUES
    ('security.login.max_failures', '5'),
    ('security.login.lock_minutes', '10');

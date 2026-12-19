-- ============================================================
-- V37__scheduled_job.sql  定时任务注册表 / 执行记录 + 管理权限
-- 分布式锁使用现有 MySQL 依赖的 GET_LOCK/RELEASE_LOCK，不引入新依赖、不建锁表
-- ============================================================

CREATE TABLE sched_job (
    job_name         VARCHAR(60)  NOT NULL COMMENT '任务名（唯一，对应处理器）',
    description      VARCHAR(200) DEFAULT NULL COMMENT '任务说明',
    cron_expression  VARCHAR(60)  NOT NULL COMMENT 'cron 表达式（6 位，秒 分 时 日 月 周；按 app.jobs.zone 解析，默认 Asia/Shanghai）',
    enabled          TINYINT(1)   NOT NULL DEFAULT 1 COMMENT '是否启用自动调度',
    last_run_at      DATETIME     DEFAULT NULL COMMENT '上次执行时间',
    last_status      VARCHAR(20)  DEFAULT NULL COMMENT '上次结果：SUCCESS/FAILED/SKIPPED',
    last_duration_ms BIGINT       DEFAULT NULL COMMENT '上次耗时（毫秒）',
    last_message     VARCHAR(500) DEFAULT NULL COMMENT '上次结果说明',
    last_trigger     VARCHAR(20)  DEFAULT NULL COMMENT '上次触发方式：CRON/MANUAL',
    last_operator_id BIGINT       DEFAULT NULL COMMENT '手动触发人',
    created_at       DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at       DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (job_name)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '定时任务注册表';

CREATE TABLE sched_job_run (
    id           BIGINT       NOT NULL AUTO_INCREMENT,
    job_name     VARCHAR(60)  NOT NULL,
    trigger_type VARCHAR(20)  NOT NULL COMMENT 'CRON/MANUAL',
    operator_id  BIGINT       DEFAULT NULL COMMENT '手动触发人',
    started_at   DATETIME     NOT NULL,
    duration_ms  BIGINT       NOT NULL DEFAULT 0,
    status       VARCHAR(20)  NOT NULL COMMENT 'SUCCESS/FAILED/SKIPPED',
    message      VARCHAR(500) DEFAULT NULL,
    created_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_job_run (job_name, id),
    KEY idx_job_run_time (started_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '定时任务执行记录';

INSERT IGNORE INTO sched_job (job_name, description, cron_expression, enabled) VALUES
    ('payment-expire',        '待确认支付流水超时自动取消（原 fixedRate 10 分钟）', '0 */10 * * * *', 1),
    ('seller-score-recalculate', '卖家评分每日全量重算', '0 0 3 * * ?', 1),
    ('visitor-expire',        '访客预约超过到访时间自动置为过期', '0 0 * * * ?', 1),
    ('inspection-generate',   '按巡检计划生成到期巡检任务', '0 5 * * * ?', 1),
    ('parking-downgrade',     '月租车辆到期自动降级为临时车', '0 15 * * * ?', 1),
    ('lease-expiry',          '租赁合同到期自动过期/释放房屋并提醒即将到期合同', '0 25 8 * * ?', 1),
    ('key-overdue',           '钥匙借用超期提醒（每日本合同每日一次）', '0 5 9 * * ?', 1),
    ('attachment-cleanup',    '清理孤儿文件与超期软删附件记录', '0 30 3 * * *', 1),
    ('sms-retry',             '短信发送失败记录重试', '0 */5 * * * *', 1);

INSERT IGNORE INTO permissions (code, module, action, description) VALUES
    ('job:read',    'job', 'read',    '查看定时任务与执行记录'),
    ('job:trigger', 'job', 'trigger', '手动触发定时任务');

INSERT IGNORE INTO role_permissions (role, permission_code) VALUES
    ('ADMIN', 'job:read'), ('ADMIN', 'job:trigger');

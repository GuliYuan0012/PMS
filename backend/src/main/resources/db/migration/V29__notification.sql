-- ============================================================
-- V29__notification.sql  站内通知（消息中心）
-- ============================================================

CREATE TABLE notification (
    id         BIGINT       NOT NULL AUTO_INCREMENT COMMENT '通知ID',
    user_id    BIGINT       NOT NULL COMMENT '接收人 sys_user.id',
    type       VARCHAR(10)  NOT NULL COMMENT 'BILL 账单 / ORDER 工单 / NOTICE 公告 / SYSTEM 系统',
    title      VARCHAR(100) NOT NULL COMMENT '标题',
    content    VARCHAR(500) NOT NULL COMMENT '内容',
    biz_id     BIGINT       DEFAULT NULL COMMENT '关联业务ID（账单/工单/合同/访客等）',
    is_read    TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '已读标志：0 未读 / 1 已读',
    created_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (id),
    KEY idx_notification_user (user_id, is_read, id),
    KEY idx_notification_user_type (user_id, type, created_at),
    CONSTRAINT ck_notification_type CHECK (type IN ('BILL', 'ORDER', 'NOTICE', 'SYSTEM'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '站内通知';

INSERT IGNORE INTO permissions (code, module, action, description) VALUES
    ('notification:read', 'notification', 'read', '查看并标记站内消息');

INSERT IGNORE INTO role_permissions (role, permission_code) VALUES
    ('RESIDENT', 'notification:read'),
    ('STAFF', 'notification:read'),
    ('ADMIN', 'notification:read');
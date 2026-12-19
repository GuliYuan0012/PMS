-- ============================================================
-- V30__sms_channel.sql  外部通道（短信）：模板配置表 + 发送记录表 + 管理权限
-- ============================================================

CREATE TABLE notification_template (
    id               BIGINT       NOT NULL AUTO_INCREMENT COMMENT '模板ID',
    code             VARCHAR(50)  NOT NULL COMMENT '模板编码（通知类型 BILL/ORDER/NOTICE/SYSTEM 或 DEFAULT）',
    channel          VARCHAR(10)  NOT NULL DEFAULT 'SMS' COMMENT '通道：SMS',
    content_template VARCHAR(500) NOT NULL COMMENT '内容模板，支持 {title} {content} {type} 占位符',
    enabled          TINYINT(1)   NOT NULL DEFAULT 1 COMMENT '是否启用',
    created_at       DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at       DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_template_code_channel (code, channel),
    CONSTRAINT ck_template_channel CHECK (channel IN ('SMS'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '通知外部通道模板';

INSERT IGNORE INTO notification_template (code, channel, content_template, enabled) VALUES
    ('BILL',    'SMS', '【物业】账单提醒：{title}。{content}', 1),
    ('ORDER',   'SMS', '【物业】工单通知：{title}。{content}', 1),
    ('NOTICE',  'SMS', '【物业】公告：{title}。{content}', 1),
    ('SYSTEM',  'SMS', '【物业】系统通知：{title}。{content}', 1),
    ('DEFAULT', 'SMS', '【物业】{title}。{content}', 1);

CREATE TABLE notification_send_record (
    id              BIGINT       NOT NULL AUTO_INCREMENT COMMENT '发送记录ID',
    notification_id BIGINT       DEFAULT NULL COMMENT '关联 notification.id',
    user_id         BIGINT       NOT NULL COMMENT '接收人 sys_user.id',
    channel         VARCHAR(10)  NOT NULL DEFAULT 'SMS' COMMENT '通道：SMS',
    phone           VARCHAR(20)  DEFAULT NULL COMMENT '接收手机号',
    template_code   VARCHAR(50)  DEFAULT NULL COMMENT '命中的模板编码',
    content         VARCHAR(500) NOT NULL COMMENT '实际发送内容（模板渲染后）',
    status          VARCHAR(10)  NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING 待发送 / SUCCESS 已发送 / FAILED 失败待重试 / SKIPPED 跳过（通道关闭等）',
    attempts        INT          NOT NULL DEFAULT 0 COMMENT '已尝试次数',
    last_error      VARCHAR(500) DEFAULT NULL COMMENT '最近一次失败原因',
    next_retry_at   DATETIME     DEFAULT NULL COMMENT '下次重试时间',
    sent_at         DATETIME     DEFAULT NULL COMMENT '发送成功时间',
    created_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_send_status (status, next_retry_at),
    KEY idx_send_notification (notification_id),
    KEY idx_send_user (user_id),
    CONSTRAINT ck_send_channel CHECK (channel IN ('SMS')),
    CONSTRAINT ck_send_status CHECK (status IN ('PENDING', 'SUCCESS', 'FAILED', 'SKIPPED'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '外部通道发送记录';

INSERT IGNORE INTO permissions (code, module, action, description) VALUES
    ('notification:manage', 'notification', 'manage', '配置通知模板/渠道');
INSERT IGNORE INTO role_permissions (role, permission_code) VALUES
    ('STAFF', 'notification:manage'), ('ADMIN', 'notification:manage');

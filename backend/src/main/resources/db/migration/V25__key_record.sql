-- ============================================================
-- V25__key_record.sql  房屋钥匙登记 / 借出归还 / 逾期提醒
-- ============================================================

CREATE TABLE key_record (
    id                 BIGINT      NOT NULL AUTO_INCREMENT COMMENT '记录ID',
    project_id         BIGINT      NOT NULL COMMENT '所属小区（由房屋推导，用于数据范围）',
    house_id           BIGINT      NOT NULL COMMENT '房屋 house.id',
    key_type           VARCHAR(10) NOT NULL COMMENT 'DOOR 入户 / UNIT 单元门 / MAILBOX 信箱',
    quantity           INT         NOT NULL COMMENT '登记总数量',
    available_quantity INT         NOT NULL COMMENT '当前可用（在库）数量',
    keeper             VARCHAR(50) DEFAULT NULL COMMENT '保管人',
    borrower           VARCHAR(50) DEFAULT NULL COMMENT '借出人',
    borrowed_at        DATETIME    DEFAULT NULL COMMENT '借出时间',
    returned_at        DATETIME    DEFAULT NULL COMMENT '归还时间',
    due_at             DATETIME    DEFAULT NULL COMMENT '应归还时间（用于逾期提醒）',
    status             VARCHAR(10) NOT NULL DEFAULT 'IN_STOCK' COMMENT 'IN_STOCK 在库 / LENT 借出中',
    created_at         DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at         DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_key_house (house_id),
    KEY idx_key_status_due (status, due_at),
    CONSTRAINT ck_key_type CHECK (key_type IN ('DOOR', 'UNIT', 'MAILBOX')),
    CONSTRAINT ck_key_status CHECK (status IN ('IN_STOCK', 'LENT')),
    CONSTRAINT ck_key_quantity CHECK (quantity > 0 AND available_quantity >= 0 AND available_quantity <= quantity)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '房屋钥匙登记与借还记录';

INSERT IGNORE INTO permissions (code, module, action, description) VALUES
    ('key:read',   'key', 'read',   '查看钥匙记录'),
    ('key:manage', 'key', 'manage', '登记钥匙/借出归还');

INSERT IGNORE INTO role_permissions (role, permission_code) VALUES
    ('STAFF', 'key:read'), ('STAFF', 'key:manage'),
    ('ADMIN', 'key:read'), ('ADMIN', 'key:manage');
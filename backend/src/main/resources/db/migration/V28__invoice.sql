-- ============================================================
-- V28__invoice.sql  发票申请 / 开票 / 作废
-- ============================================================

CREATE TABLE invoice (
    id                BIGINT       NOT NULL AUTO_INCREMENT COMMENT '发票ID',
    project_id        BIGINT       NOT NULL COMMENT '所属小区（由账单房屋推导，用于数据范围）',
    payment_id        BIGINT       NOT NULL COMMENT '关联 payment.id',
    bill_id           BIGINT       DEFAULT NULL COMMENT '关联 bill.id',
    owner_id          BIGINT       NOT NULL COMMENT '业主/付款人 sys_user.id',
    house_id          BIGINT       DEFAULT NULL COMMENT '房屋 house.id',
    title             VARCHAR(100) NOT NULL COMMENT '发票抬头',
    tax_no            VARCHAR(30)  DEFAULT NULL COMMENT '税号（专票必填）',
    amount_fen        BIGINT       NOT NULL COMMENT '开票金额（分），不得超过缴费额',
    invoice_type      VARCHAR(10)  NOT NULL DEFAULT 'NORMAL' COMMENT 'NORMAL 普票 / SPECIAL 专票',
    status            VARCHAR(10)  NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING 待开 / ISSUED 已开 / CANCELED 作废',
    invoice_no        VARCHAR(50)  DEFAULT NULL COMMENT '发票号（开票时填写，唯一）',
    issued_at         DATETIME     DEFAULT NULL COMMENT '开票时间',
    canceled_at       DATETIME     DEFAULT NULL COMMENT '作废时间',
    remark            VARCHAR(200) DEFAULT NULL COMMENT '备注/作废原因',
    -- 同一 payment 只允许一张未作废发票；作废后 active_payment_key 变 NULL，可重新申请
    active_payment_key BIGINT GENERATED ALWAYS AS (IF(status <> 'CANCELED', payment_id, NULL)) STORED COMMENT '未作废发票的 payment 键',
    created_at        DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at        DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_invoice_active_payment (active_payment_key),
    UNIQUE KEY uk_invoice_no (invoice_no),
    KEY idx_invoice_owner (owner_id, status),
    KEY idx_invoice_project (project_id),
    KEY idx_invoice_payment (payment_id),
    CONSTRAINT ck_invoice_type CHECK (invoice_type IN ('NORMAL', 'SPECIAL')),
    CONSTRAINT ck_invoice_status CHECK (status IN ('PENDING', 'ISSUED', 'CANCELED')),
    CONSTRAINT ck_invoice_amount CHECK (amount_fen > 0)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '发票';

INSERT IGNORE INTO permissions (code, module, action, description) VALUES
    ('invoice:read',   'invoice', 'read',   '查看发票'),
    ('invoice:apply',  'invoice', 'apply',  '申请开票'),
    ('invoice:manage', 'invoice', 'manage', '开票/作废');

INSERT IGNORE INTO role_permissions (role, permission_code) VALUES
    ('RESIDENT', 'invoice:read'), ('RESIDENT', 'invoice:apply'),
    ('STAFF', 'invoice:read'), ('STAFF', 'invoice:manage'),
    ('ADMIN', 'invoice:read'), ('ADMIN', 'invoice:manage');
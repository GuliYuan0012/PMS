-- ============================================================
-- V27__account_balance.sql  余额账户 / 余额流水 / 充值费用项 / 权限
-- ============================================================

CREATE TABLE account_balance (
    id              BIGINT   NOT NULL AUTO_INCREMENT COMMENT '账户ID',
    project_id      BIGINT   NOT NULL COMMENT '所属小区（用于数据范围）',
    house_id        BIGINT   DEFAULT NULL COMMENT '房屋账户 house.id（与 owner_id 二选一）',
    owner_id        BIGINT   DEFAULT NULL COMMENT '业主账户 sys_user.id（与 house_id 二选一）',
    balance_fen     BIGINT   NOT NULL DEFAULT 0 COMMENT '余额（分），不允许为负',
    last_changed_at DATETIME DEFAULT NULL COMMENT '最近变动时间',
    created_at      DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_balance_house (house_id),
    UNIQUE KEY uk_balance_owner (owner_id),
    KEY idx_balance_project (project_id),
    CONSTRAINT ck_balance_nonneg CHECK (balance_fen >= 0),
    CONSTRAINT ck_balance_target CHECK (house_id IS NOT NULL OR owner_id IS NOT NULL)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '账户余额';

CREATE TABLE account_flow (
    id                BIGINT       NOT NULL AUTO_INCREMENT COMMENT '流水ID',
    account_id        BIGINT       NOT NULL COMMENT 'account_balance.id',
    flow_type         VARCHAR(10)  NOT NULL COMMENT 'RECHARGE 充值 / DEDUCT 抵扣 / REFUND 退款',
    direction         VARCHAR(3)   NOT NULL COMMENT 'IN 入账 / OUT 出账',
    amount_fen        BIGINT       NOT NULL COMMENT '发生金额（分，正数）',
    balance_after_fen BIGINT       NOT NULL COMMENT '变动后余额（分）',
    bill_id           BIGINT       DEFAULT NULL COMMENT '关联 bill.id（可追溯）',
    payment_id        BIGINT       DEFAULT NULL COMMENT '关联 payment.id（可追溯）',
    operator_id       BIGINT       DEFAULT NULL COMMENT '操作人',
    remark            VARCHAR(200) DEFAULT NULL COMMENT '备注',
    created_at        DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_flow_account (account_id, id),
    KEY idx_flow_bill (bill_id),
    KEY idx_flow_payment (payment_id),
    CONSTRAINT ck_flow_type CHECK (flow_type IN ('RECHARGE', 'DEDUCT', 'REFUND')),
    CONSTRAINT ck_flow_direction CHECK (direction IN ('IN', 'OUT')),
    CONSTRAINT ck_flow_amount CHECK (amount_fen > 0)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '账户余额流水';

-- 余额充值费用项（金额由充值金额覆盖）
INSERT INTO fee_item (name, charge_type, unit_price_fen, enabled)
SELECT '账户充值', 'FIXED', 0, 1 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM fee_item WHERE name = '账户充值');

INSERT IGNORE INTO permissions (code, module, action, description) VALUES
    ('account:read',   'account', 'read',   '查看账户余额与流水'),
    ('account:manage', 'account', 'manage', '充值/抵扣/退款');

INSERT IGNORE INTO role_permissions (role, permission_code) VALUES
    ('STAFF', 'account:read'), ('STAFF', 'account:manage'),
    ('ADMIN', 'account:read'), ('ADMIN', 'account:manage');
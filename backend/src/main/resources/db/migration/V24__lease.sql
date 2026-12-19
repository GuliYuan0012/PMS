-- ============================================================
-- V24__lease.sql  房屋租赁合同 + 租金费用项 + 权限
-- ============================================================

CREATE TABLE lease_contract (
    id                  BIGINT       NOT NULL AUTO_INCREMENT COMMENT '合同ID',
    project_id          BIGINT       NOT NULL COMMENT '所属小区（由房屋推导，用于数据范围）',
    house_id            BIGINT       NOT NULL COMMENT '出租房屋 house.id',
    lessor_name         VARCHAR(50)  NOT NULL COMMENT '出租人',
    lessee_resident_id  BIGINT       NOT NULL COMMENT '承租人 resident.id',
    start_date          DATE         NOT NULL COMMENT '租期开始',
    end_date            DATE         NOT NULL COMMENT '租期结束',
    rent_fen            BIGINT       NOT NULL COMMENT '租金（分/期）',
    deposit_fen         BIGINT       NOT NULL DEFAULT 0 COMMENT '押金（分）',
    pay_cycle           VARCHAR(10)  NOT NULL DEFAULT 'MONTHLY' COMMENT 'MONTHLY 月付 / QUARTERLY 季付 / YEARLY 年付',
    status              VARCHAR(10)  NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE 生效 / EXPIRED 到期 / TERMINATED 终止',
    attachment_urls     TEXT         DEFAULT NULL COMMENT '附件地址，逗号分隔（走 /api/uploads/image）',
    terminated_at       DATETIME     DEFAULT NULL COMMENT '终止时间',
    created_at          DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at          DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_lease_house (house_id, start_date, end_date),
    KEY idx_lease_lessee (lessee_resident_id),
    KEY idx_lease_status (status, end_date),
    CONSTRAINT ck_lease_cycle CHECK (pay_cycle IN ('MONTHLY', 'QUARTERLY', 'YEARLY')),
    CONSTRAINT ck_lease_status CHECK (status IN ('ACTIVE', 'EXPIRED', 'TERMINATED')),
    CONSTRAINT ck_lease_period CHECK (end_date >= start_date)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '租赁合同';

-- 租金费用项（金额由合同租金覆盖，这里只作为 fee_item 挂载点）
INSERT INTO fee_item (name, charge_type, unit_price_fen, enabled)
SELECT '租金', 'FIXED', 0, 1 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM fee_item WHERE name = '租金');

INSERT IGNORE INTO permissions (code, module, action, description) VALUES
    ('lease:read',   'lease', 'read',   '查看租赁合同'),
    ('lease:manage', 'lease', 'manage', '维护租赁合同/终止/生成租金账单');

INSERT IGNORE INTO role_permissions (role, permission_code) VALUES
    ('STAFF', 'lease:read'), ('STAFF', 'lease:manage'),
    ('ADMIN', 'lease:read'), ('ADMIN', 'lease:manage');
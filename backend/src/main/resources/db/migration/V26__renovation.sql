-- ============================================================
-- V26__renovation.sql  装修备案 / 巡查 / 验收 / 违规（关联 incident）/ 押金退款流水
-- ============================================================

-- 房屋状态增加「装修中」
ALTER TABLE house DROP CHECK ck_house_status;
ALTER TABLE house ADD CONSTRAINT ck_house_status
    CHECK (status IN ('NORMAL', 'VACANT', 'OCCUPIED', 'SOLD_UNOCCUPIED', 'DISABLED', 'RENOVATING'));

CREATE TABLE renovation_record (
    id                  BIGINT       NOT NULL AUTO_INCREMENT COMMENT '记录ID',
    project_id          BIGINT       NOT NULL COMMENT '所属小区（由房屋推导）',
    house_id            BIGINT       NOT NULL COMMENT '房屋 house.id',
    owner_name          VARCHAR(50)  NOT NULL COMMENT '业主',
    company_name        VARCHAR(100) DEFAULT NULL COMMENT '装修公司',
    start_date          DATE         NOT NULL COMMENT '开工日期',
    end_date            DATE         NOT NULL COMMENT '预计完工日期',
    deposit_fen         BIGINT       NOT NULL DEFAULT 0 COMMENT '装修押金（分）',
    status              VARCHAR(20)  NOT NULL DEFAULT 'REGISTERED' COMMENT 'REGISTERED 备案 / CONSTRUCTION 施工中 / ACCEPTED 已验收 / VIOLATION 违规 / REJECTED 已驳回',
    acceptance_note     VARCHAR(500) DEFAULT NULL COMMENT '验收记录',
    accepted_at         DATETIME     DEFAULT NULL COMMENT '验收时间',
    incident_id         BIGINT       DEFAULT NULL COMMENT '违规关联 incident.id',
    deposit_bill_id     BIGINT       DEFAULT NULL COMMENT '押金账单 bill.id',
    refund_payment_id   BIGINT       DEFAULT NULL COMMENT '押金退款流水 payment.id',
    refunded_at         DATETIME     DEFAULT NULL COMMENT '押金退还时间',
    house_status_before VARCHAR(20)  DEFAULT NULL COMMENT '备案通过前房屋状态（验收后恢复）',
    remark              VARCHAR(500) DEFAULT NULL COMMENT '备注',
    created_at          DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at          DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_reno_house (house_id),
    KEY idx_reno_status (status),
    KEY idx_reno_project (project_id),
    CONSTRAINT ck_reno_status CHECK (status IN ('REGISTERED', 'CONSTRUCTION', 'ACCEPTED', 'VIOLATION', 'REJECTED')),
    CONSTRAINT ck_reno_dates CHECK (end_date >= start_date),
    CONSTRAINT ck_reno_deposit CHECK (deposit_fen >= 0)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '装修备案记录';

CREATE TABLE renovation_patrol (
    id           BIGINT       NOT NULL AUTO_INCREMENT COMMENT '巡查ID',
    renovation_id BIGINT      NOT NULL COMMENT 'renovation_record.id',
    inspector_id BIGINT       NOT NULL COMMENT '巡查人 sys_user.id',
    content      VARCHAR(500) NOT NULL COMMENT '巡查内容',
    created_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_patrol_renovation (renovation_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '装修巡查记录';

-- 装修押金费用项（金额由备案押金覆盖）
INSERT INTO fee_item (name, charge_type, unit_price_fen, enabled)
SELECT '装修押金', 'FIXED', 0, 1 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM fee_item WHERE name = '装修押金');

INSERT IGNORE INTO permissions (code, module, action, description) VALUES
    ('renovation:read',   'renovation', 'read',   '查看装修备案'),
    ('renovation:manage', 'renovation', 'manage', '审核/巡查/验收/违规处理');

INSERT IGNORE INTO role_permissions (role, permission_code) VALUES
    ('STAFF', 'renovation:read'), ('STAFF', 'renovation:manage'),
    ('ADMIN', 'renovation:read'), ('ADMIN', 'renovation:manage');
-- ============================================================
-- V3__market_order.sql  订单（支付流水）状态与唯一性约束
-- 映射：商品→bill（账单），订单→payment（支付流水），买家→住户，卖家→物业财务
-- ============================================================

-- 1) 扩展支付流水状态：新增 COMPLETED（买家确认完成）、CANCELED（取消/超时）
ALTER TABLE payment DROP CHECK ck_payment_status;
ALTER TABLE payment ADD CONSTRAINT ck_payment_status
    CHECK (status IN ('PENDING', 'SUCCESS', 'COMPLETED', 'FAILED', 'CANCELED', 'REFUNDING', 'REFUNDED'));

-- 2) 审核留痕字段
ALTER TABLE payment ADD COLUMN confirmed_at DATETIME NULL COMMENT '卖家确认时间';
ALTER TABLE payment ADD COLUMN completed_at DATETIME NULL COMMENT '买家确认完成时间';
ALTER TABLE payment ADD COLUMN remark VARCHAR(200) NULL COMMENT '驳回原因/取消原因';

-- 3) 生成列 + 唯一索引：
--    同一买家对同一账单同时只能有一笔进行中（PENDING）的订单
ALTER TABLE payment ADD COLUMN active_payment_key VARCHAR(64)
    GENERATED ALWAYS AS (IF(status = 'PENDING', CONCAT(bill_id, ':', payer_id), NULL)) STORED
    COMMENT '进行中订单的 账单:买家 键';

ALTER TABLE payment ADD UNIQUE KEY uk_active_payment (active_payment_key);

-- 4) 查询索引：按买家筛"我的订单"、按账单查"收到的订单"
ALTER TABLE payment ADD KEY idx_payment_payer (payer_id, status);
ALTER TABLE payment ADD KEY idx_payment_status_created (status, created_at);

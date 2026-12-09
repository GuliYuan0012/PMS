-- ============================================================
-- V4__repair_review.sql  工单评价（V3 已被 market_order 占用）
-- 映射：订单→repair_order，买家→报修住户，卖家→维修工，completed→COMPLETED
-- 注意：编号为 V4，因为 V3 已用于 payment 扩展（V3__market_order.sql）
-- ============================================================

CREATE TABLE repair_review (
    id          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    order_id    BIGINT       NOT NULL COMMENT 'repair_order.id，一单一评',
    reviewer_id BIGINT       NOT NULL COMMENT '评价人（报修住户）',
    worker_id   BIGINT       NULL COMMENT '被评价维修工',
    rating      TINYINT      NOT NULL COMMENT '评分 1~5',
    content     VARCHAR(200) NULL COMMENT '评价内容，≤200 字',
    created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_review_order (order_id),
    KEY idx_review_worker (worker_id, created_at),
    CONSTRAINT ck_review_rating CHECK (rating BETWEEN 1 AND 5)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '工单评价';

-- 权限点：评价创建（住户）、评价查看（员工）
INSERT IGNORE INTO permissions (code, module, action, description) VALUES
    ('review:create', 'review', 'create', '对已完成的工单提交评价'),
    ('review:read',   'review', 'read',   '查看维修工的评价列表');

INSERT IGNORE INTO role_permissions (role, permission_code) VALUES
    ('RESIDENT', 'review:create'),
    ('RESIDENT', 'review:read'),
    ('STAFF', 'review:read'),
    ('ADMIN', 'review:read');

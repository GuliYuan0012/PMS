-- ============================================================
-- V6__review_report.sql  评价举报 + 评分配置补齐
-- 依据：docs/08-卖家排名.md §八（v0.3 公式）
-- ============================================================

CREATE TABLE review_reports (
    id          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    review_id   BIGINT       NOT NULL COMMENT 'repair_review.id',
    reporter_id BIGINT       NOT NULL COMMENT '举报人 sys_user.id',
    reason      VARCHAR(200) NOT NULL COMMENT '举报理由',
    status      VARCHAR(20)  NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/UPHELD/REJECTED',
    handled_by  BIGINT       NULL COMMENT '处理人',
    handled_at  DATETIME     NULL COMMENT '处理时间',
    created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_report_review_reporter (review_id, reporter_id),
    KEY idx_report_status (status),
    CONSTRAINT ck_report_status CHECK (status IN ('PENDING', 'UPHELD', 'REJECTED'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '评价举报';

-- 补齐 v0.3 公式所需配置（INSERT IGNORE，不覆盖已有值）
INSERT IGNORE INTO ranking_config (config_key, config_value) VALUES
    ('sample.full',          '20'),
    ('penalty.cancel_factor','0.3'),
    ('penalty.report',       '5.0'),
    ('anti_brush.pair_limit','3'),
    ('buyer.new_days',       '7'),
    ('buyer.new_weight',     '0.5');

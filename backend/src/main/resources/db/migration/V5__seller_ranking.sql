-- ============================================================
-- V5__seller_ranking.sql  卖家（维修工）排名基础表与默认配置
-- 依据：docs/08-卖家排名.md
-- 说明：V1~V4 已执行，本脚本只做增量新增，不改动任何已有表与数据
-- 编号说明：V2 已被 V2__permissions.sql 占用，故本次为 V5
-- ============================================================

-- ------------------------------------------------------------
-- 1. seller_profiles 卖家认证信息
-- ------------------------------------------------------------
CREATE TABLE seller_profiles (
    id               BIGINT   NOT NULL AUTO_INCREMENT COMMENT '主键',
    user_id          BIGINT   NOT NULL COMMENT '卖家（维修工）sys_user.id',
    student_verified TINYINT(1) NOT NULL DEFAULT 0 COMMENT '实名/学号是否已认证',
    contact_verified TINYINT(1) NOT NULL DEFAULT 0 COMMENT '联系方式是否已认证',
    created_at       DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at       DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_seller_profile_user (user_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '卖家认证信息';

-- ------------------------------------------------------------
-- 2. seller_scores 卖家当前得分
-- ------------------------------------------------------------
CREATE TABLE seller_scores (
    id          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    user_id     BIGINT       NOT NULL COMMENT '卖家 sys_user.id',
    score       DECIMAL(5,2) NOT NULL DEFAULT 0.00 COMMENT '综合得分 0~5',
    level       VARCHAR(20)  NOT NULL DEFAULT 'BRONZE' COMMENT 'BRONZE/SILVER/GOLD/PLATINUM',
    detail_json JSON         NULL COMMENT '分项明细（各维度得分与样本量）',
    frozen      TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '是否冻结（申诉/风控期间不参与排名）',
    updated_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_seller_score_user (user_id),
    KEY idx_seller_score_rank (frozen, score)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '卖家得分';

-- ------------------------------------------------------------
-- 3. score_history 得分变更历史
-- ------------------------------------------------------------
CREATE TABLE score_history (
    id         BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    user_id    BIGINT       NOT NULL COMMENT '卖家 sys_user.id',
    old_score  DECIMAL(5,2) NULL COMMENT '变更前得分',
    new_score  DECIMAL(5,2) NOT NULL COMMENT '变更后得分',
    reason     VARCHAR(200) NOT NULL COMMENT '变更原因（如 日结重算、申诉冻结）',
    created_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_score_history_user (user_id, created_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '得分变更历史';

-- ------------------------------------------------------------
-- 4. ranking_config 排名参数（键值对，可在线调整）
-- ------------------------------------------------------------
CREATE TABLE ranking_config (
    config_key   VARCHAR(64)  NOT NULL COMMENT '配置键',
    config_value VARCHAR(500) NOT NULL COMMENT '配置值（数值或 JSON）',
    updated_by   BIGINT       NULL COMMENT '最后修改人 sys_user.id',
    updated_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (config_key)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '排名配置';

-- ------------------------------------------------------------
-- 5. 默认配置（与 docs/08-卖家排名.md §七 一致）
-- ------------------------------------------------------------
INSERT IGNORE INTO ranking_config (config_key, config_value) VALUES
    ('weight.rating',       '0.6'),
    ('weight.sample',       '0.4'),
    ('prior.mean',          '3.5'),
    ('prior.count',         '5'),
    ('deal.cap',            '30'),
    ('level.thresholds',    '{"SILVER":3.80,"GOLD":4.30,"PLATINUM":4.60}'),
    ('window.days',         '180'),
    ('decay.floor',         '0.3'),
    ('rank.top_n',          '20'),
    ('rank.min_reviews',    '3');

-- ============================================================
-- V7__rank_sort_config.sql  商品列表综合排序权重
-- rank = w_seller × 卖家分数/100 + w_fresh × 新鲜度
-- ============================================================

INSERT IGNORE INTO ranking_config (config_key, config_value) VALUES
    ('rank.weight.seller',    '0.6'),
    ('rank.weight.freshness', '0.4'),
    ('rank.fresh_days',       '7'),
    ('rank.default_seller_score', '35');

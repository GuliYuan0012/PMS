package com.pms.service;

import com.pms.entity.SysUser;
import com.pms.repository.SysUserRepository;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 卖家统计数据汇总（含防刷规则）。
 *
 * <p>规则（对应需求第 2 条）：
 * <ol>
 *   <li>同一对「买家-卖家」只统计**最早 3 个已完成工单**及其评价；</li>
 *   <li>注册不满 7 天的买家，其评价按 **0.5 权重**计入（reviewSum 与 reviewCount 都乘 0.5）；</li>
 *   <li>被举报且核实（UPHELD）的评价**不计入**。</li>
 * </ol>
 *
 * <p>数据映射：orders → repair_order，reviews → repair_review，items → 工单所属房屋（仅用于去重键）。
 */
@Service
public class SellerStatsService {

    private final JdbcTemplate jdbc;
    private final SysUserRepository userRepository;

    public SellerStatsService(JdbcTemplate jdbc, SysUserRepository userRepository) {
        this.jdbc = jdbc;
        this.userRepository = userRepository;
    }

    /** 汇总某卖家（维修工）的统计。 */
    @Transactional(readOnly = true)
    public SellerStats collect(Long workerId) {
        Map<String, String> cfg = loadConfig();
        int pairLimit = intOf(cfg, "anti_brush.pair_limit", 3);
        int newBuyerDays = intOf(cfg, "buyer.new_days", 7);
        double newBuyerWeight = doubleOf(cfg, "buyer.new_weight", 0.5);

        // 已完成工单：按买家分组，只保留最早 pairLimit 个
        List<Map<String, Object>> orders = jdbc.queryForList("""
                SELECT o.id, o.creator_id, o.completed_at,
                       ROW_NUMBER() OVER (PARTITION BY o.creator_id ORDER BY o.completed_at, o.id) AS rn
                  FROM repair_order o
                 WHERE o.assignee_id = ?
                   AND o.status = 'COMPLETED'
                """, workerId);

        java.util.Set<Long> countedOrderIds = new java.util.HashSet<>();
        java.util.Set<Long> buyerIds = new java.util.HashSet<>();
        for (Map<String, Object> row : orders) {
            long orderId = ((Number) row.get("id")).longValue();
            int rn = ((Number) row.get("rn")).intValue();
            if (rn <= pairLimit) {
                countedOrderIds.add(orderId);
                buyerIds.add(((Number) row.get("creator_id")).longValue());
            }
        }

        // 买家注册时间：用于"新买家半权重"
        Map<Long, java.time.LocalDateTime> buyerRegisteredAt = new HashMap<>();
        for (Long buyerId : buyerIds) {
            userRepository.findById(buyerId)
                    .map(SysUser::getCreatedAt)
                    .ifPresent(t -> buyerRegisteredAt.put(buyerId, t));
        }

        // 评价：只取被统计工单下的评价，剔除举报成立的
        double ratingSum = 0d;
        double reviewCount = 0d;
        if (!countedOrderIds.isEmpty()) {
            String inSql = String.join(",", countedOrderIds.stream().map(x -> "?").toList());
            Object[] args = countedOrderIds.toArray();
            List<Map<String, Object>> reviews = jdbc.queryForList("""
                    SELECT r.rating, r.reviewer_id, r.created_at
                      FROM repair_review r
                     WHERE r.order_id IN (%s)
                       AND NOT EXISTS (SELECT 1 FROM review_reports rp
                                        WHERE rp.review_id = r.id AND rp.status = 'UPHELD')
                    """.formatted(inSql), args);

            for (Map<String, Object> row : reviews) {
                double rating = ((Number) row.get("rating")).doubleValue();
                long reviewerId = ((Number) row.get("reviewer_id")).longValue();
                java.time.LocalDateTime reviewAt = toLocalDateTime(row.get("created_at"));
                java.time.LocalDateTime registeredAt = buyerRegisteredAt.get(reviewerId);
                boolean newBuyer = registeredAt != null && reviewAt != null
                        && reviewAt.isBefore(registeredAt.plusDays(newBuyerDays));
                double weight = newBuyer ? newBuyerWeight : 1.0;
                ratingSum += rating * weight;
                reviewCount += weight;
            }
        }

        int dealCount = countedOrderIds.size();
        int cancelCount = jdbc.queryForObject("""
                SELECT COUNT(*) FROM repair_order
                 WHERE assignee_id = ? AND status = 'CANCELED'
                """, Integer.class, workerId);
        int reportCount = jdbc.queryForObject("""
                SELECT COUNT(*) FROM review_reports rp
                  JOIN repair_review r ON r.id = rp.review_id
                 WHERE r.worker_id = ? AND rp.status = 'UPHELD'
                """, Integer.class, workerId);

        double avgHours = jdbc.query("SELECT AVG(TIMESTAMPDIFF(MINUTE, created_at, completed_at)) / 60.0 "
                        + "FROM repair_order WHERE assignee_id = ? AND status = 'COMPLETED' AND completed_at IS NOT NULL",
                (rs, i) -> {
                    double v = rs.getDouble(1);
                    return rs.wasNull() ? null : v;
                }, workerId).stream().filter(java.util.Objects::nonNull).findFirst().orElse(-1d);

        return new SellerStats(ratingSum, reviewCount, dealCount, cancelCount, reportCount, avgHours);
    }

    /** 读取 ranking_config 全部键值。 */
    @Transactional(readOnly = true)
    public Map<String, String> loadConfig() {
        Map<String, String> map = new HashMap<>();
        jdbc.query("SELECT config_key, config_value FROM ranking_config",
                rs -> {
                    map.put(rs.getString("config_key"), rs.getString("config_value"));
                });
        return map;
    }

    /** 由 DB 配置构造计算器参数；缺失项回落实到默认值。 */
    public RankingConfig toRankingConfig(Map<String, String> cfg) {
        RankingConfig d = RankingConfig.defaults();
        return new RankingConfig(
                doubleOf(cfg, "weight.dim.rating", d.wRating()),
                doubleOf(cfg, "weight.dim.sample", d.wSample()),
                doubleOf(cfg, "weight.dim.completion", d.wCompletion()),
                doubleOf(cfg, "weight.dim.speed", d.wSpeed()),
                doubleOf(cfg, "weight.dim.reputation", d.wReputation()),
                doubleOf(cfg, "prior.mean", d.priorMean()),
                intOf(cfg, "prior.count", d.priorCount()),
                intOf(cfg, "sample.full", d.sampleFull()),
                doubleOf(cfg, "penalty.cancel_factor", d.cancelFactor()),
                doubleOf(cfg, "penalty.report", d.reportPenalty()),
                doubleOf(cfg, "speed.target_hours", d.speedTargetHours()));
    }

    private static double doubleOf(Map<String, String> cfg, String key, double def) {
        try {
            String v = cfg.get(key);
            return v == null ? def : Double.parseDouble(v);
        } catch (NumberFormatException e) {
            return def;
        }
    }

    private static int intOf(Map<String, String> cfg, String key, int def) {
        try {
            String v = cfg.get(key);
            return v == null ? def : (int) Double.parseDouble(v);
        } catch (NumberFormatException e) {
            return def;
        }
    }

    private static java.time.LocalDateTime toLocalDateTime(Object value) {
        if (value instanceof java.sql.Timestamp ts) {
            return ts.toLocalDateTime();
        }
        if (value instanceof java.time.LocalDateTime ldt) {
            return ldt;
        }
        return null;
    }
}

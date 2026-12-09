package com.pms.service;

import com.pms.dto.response.MyScoreResponse;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 卖家得分重算。
 *
 * <p>读取 {@code ranking_config} → 汇总统计（{@link SellerStatsService}）→ 纯函数计算
 * （{@link SellerScoreCalculator}）→ 写 {@code seller_scores} 与 {@code score_history}。
 * {@code frozen = true} 的卖家跳过。
 */
@Service
public class SellerScoreService {

    private static final Logger log = LoggerFactory.getLogger(SellerScoreService.class);

    private final JdbcTemplate jdbc;
    private final SellerStatsService statsService;

    public SellerScoreService(JdbcTemplate jdbc, SellerStatsService statsService) {
        this.jdbc = jdbc;
        this.statsService = statsService;
    }

    /**
     * 重算单个卖家。
     *
     * @param userId 卖家（维修工）id
     * @param reason 触发原因，写入 score_history
     * @return 计算结果；卖家被冻结或不存在时返回 null
     */
    @Transactional(rollbackFor = Exception.class)
    public ScoreResult recalculate(Long userId, String reason) {
        Map<String, Object> current = findScore(userId);
        if (current != null && Boolean.TRUE.equals(current.get("frozen"))) {
            log.info("卖家 {} 已冻结，跳过重算", userId);
            return null;
        }

        RankingConfig config = statsService.toRankingConfig(statsService.loadConfig());
        SellerStats stats = statsService.collect(userId);
        ScoreResult result = SellerScoreCalculator.calcScore(stats, config);

        BigDecimal oldScore = current == null ? null : (BigDecimal) current.get("score");
        upsertScore(userId, result);
        if (oldScore == null || oldScore.doubleValue() != result.score()) {
            insertHistory(userId, oldScore == null ? null : oldScore.doubleValue(), result.score(), reason);
        }
        log.info("卖家 {} 重算完成：{} → {}（{}）", userId, oldScore, result.score(), result.level());
        return result;
    }

    /** 每天凌晨 3 点全量重算，跳过冻结与无认证记录的卖家。 */
    @Scheduled(cron = "0 0 3 * * ?")
    public void recalculateAll() {
        List<Long> userIds = jdbc.queryForList(
                "SELECT p.user_id FROM seller_profiles p "
                        + "LEFT JOIN seller_scores s ON s.user_id = p.user_id "
                        + "WHERE COALESCE(s.frozen, 0) = 0", Long.class);
        int ok = 0;
        for (Long id : userIds) {
            try {
                if (recalculate(id, "每日全量重算") != null) {
                    ok++;
                }
            } catch (Exception ex) {
                log.error("卖家 {} 重算失败", id, ex);
            }
        }
        log.info("[定时任务] 评分全量重算完成：{} 个卖家", ok);
    }

    private Map<String, Object> findScore(Long userId) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT score, frozen FROM seller_scores WHERE user_id = ?", userId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private void upsertScore(Long userId, ScoreResult result) {
        jdbc.update("""
                INSERT INTO seller_scores (user_id, score, level, detail_json, frozen)
                VALUES (?, ?, ?, ?, 0)
                ON DUPLICATE KEY UPDATE score = VALUES(score), level = VALUES(level),
                                        detail_json = VALUES(detail_json)
                """, userId, result.score(), result.level(), toJson(result.detail()));
    }

    private void insertHistory(Long userId, Double oldScore, double newScore, String reason) {
        jdbc.update("INSERT INTO score_history (user_id, old_score, new_score, reason) VALUES (?, ?, ?, ?)",
                userId, oldScore, newScore, reason);
    }

    /** 极简 JSON 序列化，避免为纯函数场景引入对象映射依赖。 */
    private String toJson(Map<String, Object> detail) {
        StringBuilder sb = new StringBuilder("{");
        boolean first = true;
        for (Map.Entry<String, Object> e : detail.entrySet()) {
            if (!first) {
                sb.append(',');
            }
            first = false;
            sb.append('"').append(e.getKey()).append("\":");
            Object v = e.getValue();
            if (v instanceof Number || v instanceof Boolean) {
                sb.append(v);
            } else {
                sb.append('"').append(String.valueOf(v).replace("\"", "\\\"")).append('"');
            }
        }
        return sb.append('}').toString();
    }

    /**
     * 卖家自查：总分 + 五维度 + 一条改进建议。
     * 维度全部由真实数据推导，不返回给他人。
     */
    @Transactional(readOnly = true)
    public MyScoreResponse myScore(Long userId) {
        RankingConfig config = statsService.toRankingConfig(statsService.loadConfig());
        SellerStats stats = statsService.collect(userId);
        ScoreResult result = SellerScoreCalculator.calcScore(stats, config);

        double ratingPct = stats.reviewCount() > 0
                ? Math.min(100, stats.weightedRatingSum() / (stats.reviewCount() * 5) * 100)
                : config.priorMean() / 5 * 100;
        double samplePct = Math.min(100, stats.reviewCount() / config.sampleFull() * 100);
        int totalOrders = stats.dealCount() + stats.cancelCount();
        double completionPct = totalOrders == 0 ? 0 : stats.dealCount() * 100.0 / totalOrders;
        double avgHours = avgCompletionHours(userId);
        double speedPct = avgHours < 0 ? 0 : Math.max(0, 100 - Math.min(avgHours, 72) * 100 / 72);
        double reputationPct = Math.max(0, 100 - stats.reportCount() * 10);

        List<MyScoreResponse.Dimension> dims = new ArrayList<>();
        dims.add(new MyScoreResponse.Dimension("rating", "评分质量", round1(ratingPct)));
        dims.add(new MyScoreResponse.Dimension("sample", "样本充分度", round1(samplePct)));
        dims.add(new MyScoreResponse.Dimension("completion", "完成率", round1(completionPct)));
        dims.add(new MyScoreResponse.Dimension("speed", "处理时效", round1(speedPct)));
        dims.add(new MyScoreResponse.Dimension("reputation", "口碑", round1(reputationPct)));

        MyScoreResponse.Dimension weakest = dims.stream()
                .min(java.util.Comparator.comparingDouble(MyScoreResponse.Dimension::value))
                .orElse(dims.get(0));

        return new MyScoreResponse(result.score(), result.level(), dims, suggest(weakest));
    }

    private String suggest(MyScoreResponse.Dimension weakest) {
        return switch (weakest.key()) {
            case "rating" -> "优先提升服务质量：近期的低分评价对总分影响最大，建议回访差评住户。";
            case "sample" -> "评价样本偏少：完成工单后主动提醒住户评价，样本达到 20 条才能拿满权重。";
            case "completion" -> "取消率偏高：接单前确认可到场，减少「无法入户」导致的取消。";
            case "speed" -> "处理偏慢：建议缩短接单到完工的时间，72 小时内完成为最佳。";
            default -> "存在举报成立记录：请核对被举报的评价内容并改进，举报扣分影响较大。";
        };
    }

    /** 平均完工时长（小时）；无数据返回 -1。 */
    private double avgCompletionHours(Long userId) {
        List<Double> rows = jdbc.query("""
                SELECT AVG(TIMESTAMPDIFF(MINUTE, created_at, completed_at)) / 60.0
                  FROM repair_order
                 WHERE assignee_id = ? AND status = 'COMPLETED' AND completed_at IS NOT NULL
                """, (rs, i) -> {
            double v = rs.getDouble(1);
            // AVG 在无数据时返回 NULL，getDouble 会得到 0，必须用 wasNull 区分
            return rs.wasNull() ? null : v;
        }, userId);
        if (rows.isEmpty() || rows.get(0) == null) {
            return -1;
        }
        return rows.get(0);
    }

    private double round1(double v) {
        return Math.round(v * 10d) / 10d;
    }
}

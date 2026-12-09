package com.pms.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 卖家评分：纯函数，不触碰数据库/环境/时钟。
 *
 * <pre>
 * R  = 有评价 ? Σrating/(n×5) : priorMean/5
 * S  = min(n/sampleFull, 1)
 * C  = 成交单/(成交+取消)
 * SP = 1 - min(平均工时/speedTarget, 1)      // 无数据记 0
 * RE = max(0, 1 - 举报成立数×0.1)
 * base    = 100 × Σ(wi×di) / Σwi
 * penalty = 取消率×100×cancelFactor + 举报数×reportPenalty
 * score   = clamp(base - penalty, 0, 100)
 * </pre>
 */
public final class SellerScoreCalculator {

    private SellerScoreCalculator() {
    }

    public static ScoreResult calcScore(SellerStats stats, RankingConfig config) {
        RankingConfig cfg = (config == null ? RankingConfig.defaults() : config).sanitized();
        SellerStats s = stats == null ? new SellerStats(0d, 0d, 0, 0, 0, -1) : stats;

        boolean hasReviews = s.reviewCount() > 0 && s.weightedRatingSum() > 0;
        double r = hasReviews ? s.weightedRatingSum() / (s.reviewCount() * 5.0) : cfg.priorMean() / 5.0;
        r = clamp01(r);

        double sample = cfg.sampleFull() > 0 ? Math.min(s.reviewCount() / cfg.sampleFull(), 1d) : 0d;
        sample = clamp01(sample);

        int totalOrders = s.dealCount() + s.cancelCount();
        double completion = totalOrders <= 0 ? 0d : (double) s.dealCount() / totalOrders;
        completion = clamp01(completion);

        double speed = (s.avgCompletionHours() < 0 || cfg.speedTargetHours() <= 0)
                ? 0d
                : clamp01(1d - Math.min(s.avgCompletionHours() / cfg.speedTargetHours(), 1d));

        double reputation = clamp01(1d - s.reportCount() * 0.1);

        double weightSum = cfg.weightSum();
        double base = weightSum <= 0 ? 0d : 100d * (
                cfg.wRating() * r
                        + cfg.wSample() * sample
                        + cfg.wCompletion() * completion
                        + cfg.wSpeed() * speed
                        + cfg.wReputation() * reputation) / weightSum;

        double cancelPenalty = s.cancelRate() * 100d * cfg.cancelFactor();
        double reportPenalty = s.reportCount() * cfg.reportPenalty();
        double penalty = cancelPenalty + reportPenalty;

        double raw = base - penalty;
        if (!Double.isFinite(raw)) {
            raw = 0d;
        }
        double score = round1(clamp(raw, 0d, 100d));

        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("rating", round1(r * 100));
        detail.put("sample", round1(sample * 100));
        detail.put("completion", round1(completion * 100));
        detail.put("speed", round1(speed * 100));
        detail.put("reputation", round1(reputation * 100));
        detail.put("base", round1(base));
        detail.put("cancelRate", round1(s.cancelRate() * 100));
        detail.put("cancelPenalty", round1(cancelPenalty));
        detail.put("reportCount", s.reportCount());
        detail.put("reportPenalty", round1(reportPenalty));
        detail.put("reviewCount", s.reviewCount());
        detail.put("priorUsed", !hasReviews);
        detail.putAll(cfg.toDetail());

        return new ScoreResult(score, levelOf(score), detail, round1(penalty));
    }

    public static String levelOf(double score) {
        if (score < 60) {
            return "新手";
        }
        if (score < 80) {
            return "良好";
        }
        if (score < 90) {
            return "优秀";
        }
        return "卓越";
    }

    private static double clamp01(double v) {
        return clamp(v, 0d, 1d);
    }

    private static double clamp(double v, double min, double max) {
        if (!Double.isFinite(v)) {
            return min;
        }
        return Math.max(min, Math.min(max, v));
    }

    private static double round1(double v) {
        return BigDecimal.valueOf(v).setScale(1, RoundingMode.HALF_UP).doubleValue();
    }
}
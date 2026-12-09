package com.pms.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 纯函数测试：五维加权 − 处罚。 */
class SellerScoreCalculatorTest {

    private final RankingConfig config = RankingConfig.defaults();

    /** 4.55 均分、14 条评价、20 单、平均 10 小时完工。 */
    private SellerStats activeSeller(int cancelCount, int reportCount) {
        return new SellerStats(63.7, 14d, 20, cancelCount, reportCount, 10d);
    }

    @Test
    @DisplayName("新卖家：仅先验与口碑，得 36.0 分、新手")
    void newSeller() {
        ScoreResult result = SellerScoreCalculator.calcScore(
                new SellerStats(0, 0, 0, 0, 0, -1), config);

        assertThat(result.score()).isEqualTo(36.0);
        assertThat(result.level()).isEqualTo("新手");
        assertThat(result.penalty()).isZero();
        assertThat(result.detail()).containsEntry("priorUsed", true);
    }

    @Test
    @DisplayName("活跃卖家：五维加权得 89.2 分、优秀")
    void activeSeller() {
        ScoreResult result = SellerScoreCalculator.calcScore(activeSeller(0, 0), config);

        assertThat(result.score()).isEqualTo(89.2);
        assertThat(result.level()).isEqualTo("优秀");
        assertThat(result.penalty()).isZero();
    }

    @Test
    @DisplayName("取消率 50%：扣 15 分")
    void highCancelRate() {
        ScoreResult result = SellerScoreCalculator.calcScore(
                new SellerStats(63.7, 14d, 10, 10, 0, 10d), config);

        assertThat(result.penalty()).isEqualTo(15.0);
        assertThat(result.score()).isEqualTo(64.2);
        assertThat(result.level()).isEqualTo("良好");
    }

    @Test
    @DisplayName("举报成立 3 次：扣 15 分且口碑维度降到 70")
    void threeReports() {
        ScoreResult result = SellerScoreCalculator.calcScore(activeSeller(0, 3), config);

        assertThat(result.penalty()).isEqualTo(15.0);
        assertThat(result.detail()).containsEntry("reputation", 70.0);
        assertThat(result.score()).isLessThan(89.2);
    }

    @Test
    @DisplayName("权重之和不为 1 时按比例归一，不产生 NaN")
    void weightsAreNormalized() {
        RankingConfig abnormal = new RankingConfig(0.3, 0.3, 0.3, 0.3, 0.3, 3.5, 5, 20, 0.3, 5.0, 72);
        ScoreResult result = SellerScoreCalculator.calcScore(activeSeller(0, 0), abnormal);
        assertThat(Double.isFinite(result.score())).isTrue();
        assertThat(result.score()).isBetween(0.0, 100.0);
    }

    @Test
    @DisplayName("边界：null 输入、非法配置不产生 NaN/Infinity")
    void neverProducesNaN() {
        ScoreResult nullStats = SellerScoreCalculator.calcScore(null, null);
        assertThat(nullStats.score()).isEqualTo(36.0);

        RankingConfig broken = new RankingConfig(0, 0, 0, 0, 0, 0, -1, 0, -5, -5, 0);
        ScoreResult result = SellerScoreCalculator.calcScore(
                new SellerStats(0, 0, 0, 0, 0, -1), broken);
        assertThat(Double.isFinite(result.score())).isTrue();
        assertThat(result.score()).isBetween(0.0, 100.0);
    }

    @Test
    @DisplayName("边界：分数夹取在 0~100")
    void scoreIsClamped() {
        ScoreResult floored = SellerScoreCalculator.calcScore(
                new SellerStats(100d, 20d, 1, 99, 100, 0d), config);
        assertThat(floored.score()).isZero();

        ScoreResult top = SellerScoreCalculator.calcScore(
                new SellerStats(100d, 20d, 50, 0, 0, 5d), config);
        assertThat(top.score()).isEqualTo(99.0);
        assertThat(top.level()).isEqualTo("卓越");
    }
}

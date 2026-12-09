package com.pms.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

/**
 * 卖家统计防刷规则测试：只统计最早 3 单、新买家半权重、举报成立剔除。
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class SellerStatsServiceTest {

    private static final long WORKER = 901L;
    private static final long OLD_BUYER = 911L;
    private static final long NEW_BUYER = 912L;
    private static final long REPORTED_BUYER = 913L;

    @Autowired private SellerStatsService statsService;
    @Autowired private JdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        insertUser(OLD_BUYER, LocalDateTime.now().minusMonths(10));
        insertUser(NEW_BUYER, LocalDateTime.of(2026, 12, 1, 0, 0));
        insertUser(REPORTED_BUYER, LocalDateTime.now().minusMonths(10));

        // 同一买家 5 个已完成工单 → 只应统计最早 3 个
        for (int i = 1; i <= 5; i++) {
            long orderId = insertOrder(OLD_BUYER, LocalDateTime.of(2026, 11, i, 10, 0));
            insertReview(orderId, OLD_BUYER, 5, LocalDateTime.of(2026, 11, i, 12, 0));
        }
        // 新买家（注册 4 天前评价）→ 0.5 权重
        long newOrder = insertOrder(NEW_BUYER, LocalDateTime.of(2026, 12, 4, 10, 0));
        insertReview(newOrder, NEW_BUYER, 5, LocalDateTime.of(2026, 12, 5, 10, 0));

        // 举报成立的评价 → 不计入
        long reportedOrder = insertOrder(REPORTED_BUYER, LocalDateTime.of(2026, 12, 3, 10, 0));
        long reportedReview = insertReview(reportedOrder, REPORTED_BUYER, 1,
                LocalDateTime.of(2026, 12, 3, 12, 0));
        jdbc.update("INSERT INTO review_reports (review_id, reporter_id, reason, status) VALUES (?, ?, ?, 'UPHELD')",
                reportedReview, REPORTED_BUYER, "恶意差评");
    }

    private void insertUser(long id, LocalDateTime createdAt) {
        jdbc.update("INSERT INTO sys_user (id, phone, password, real_name, user_type, status, created_at) "
                        + "VALUES (?, ?, 'x', ?, 'RESIDENT', 'ACTIVE', ?)",
                id, "139" + id, "买家" + id, createdAt);
    }

    private long insertOrder(long buyerId, LocalDateTime completedAt) {
        jdbc.update("""
                INSERT INTO repair_order (house_id, creator_id, category, description, urgency, source,
                                          status, assignee_id, completed_at, created_at)
                VALUES (1, ?, 'WATER', '测试工单', 'NORMAL', 'RESIDENT', 'COMPLETED', ?, ?, ?)
                """, buyerId, WORKER, completedAt, completedAt.minusDays(1));
        return jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }

    private long insertReview(long orderId, long reviewerId, int rating, LocalDateTime at) {
        jdbc.update("""
                INSERT INTO repair_review (order_id, reviewer_id, worker_id, rating, content, created_at)
                VALUES (?, ?, ?, ?, '测试评价', ?)
                """, orderId, reviewerId, WORKER, rating, at);
        return jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }

    @Test
    @DisplayName("防刷：同一买家只取最早 3 单，新买家评价按 0.5 计，举报成立剔除")
    void applyAntiBrushRules() {
        SellerStats stats = statsService.collect(WORKER);

        // 3 条老买家 5 星 + 1 条新买家 5 星 ×0.5；举报成立那条（1 星）被剔除
        assertThat(stats.reviewCount()).isEqualTo(3.5);
        assertThat(stats.weightedRatingSum()).isEqualTo(17.5);
        assertThat(stats.dealCount()).isEqualTo(5);
        assertThat(stats.reportCount()).isEqualTo(1);
        assertThat(stats.cancelRate()).isZero();
    }

    @Test
    @DisplayName("配置读取：能从 ranking_config 拼出计算参数")
    void loadConfig() {
        RankingConfig config = statsService.toRankingConfig(statsService.loadConfig());
        assertThat(config.wRating()).isEqualTo(0.3);
        assertThat(config.priorMean()).isEqualTo(3.5);
        assertThat(config.reportPenalty()).isEqualTo(5.0);
        assertThat(config.sampleFull()).isEqualTo(20);
    }
}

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
 * 卖家得分重算：写 seller_scores、记 score_history、冻结跳过。
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class SellerScoreServiceTest {

    private static final long WORKER = 902L;
    private static final long BUYER = 921L;

    @Autowired private SellerScoreService scoreService;
    @Autowired private JdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        jdbc.update("INSERT INTO sys_user (id, phone, password, real_name, user_type, status, created_at) "
                        + "VALUES (?, '13900000902', 'x', '维修工902', 'STAFF', 'ACTIVE', ?)",
                WORKER, LocalDateTime.now().minusYears(1));
        jdbc.update("INSERT INTO sys_user (id, phone, password, real_name, user_type, status, created_at) "
                        + "VALUES (?, '13900000921', 'x', '买家921', 'RESIDENT', 'ACTIVE', ?)",
                BUYER, LocalDateTime.now().minusMonths(6));
        jdbc.update("INSERT INTO seller_profiles (user_id, student_verified, contact_verified) VALUES (?, 1, 1)", WORKER);

        // 14 条 5 星评价对应 14 个已完成工单 → 期望 82.6 分（与纯函数测试同口径）
        for (int i = 1; i <= 14; i++) {
            jdbc.update("""
                    INSERT INTO repair_order (house_id, creator_id, category, description, urgency, source,
                                              status, assignee_id, completed_at, created_at)
                    VALUES (1, ?, 'WATER', '评分用', 'NORMAL', 'RESIDENT', 'COMPLETED', ?, ?, ?)
                    """, BUYER, WORKER,
                    LocalDateTime.of(2026, 11, 1, 10, 0).plusDays(i),
                    LocalDateTime.of(2026, 11, 1, 9, 0).plusDays(i));
            long orderId = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
            jdbc.update("""
                    INSERT INTO repair_review (order_id, reviewer_id, worker_id, rating, content, created_at)
                    VALUES (?, ?, ?, 5, '好评', ?)
                    """, orderId, BUYER, WORKER, LocalDateTime.of(2026, 11, 2, 10, 0).plusDays(i));
        }
    }

    @Test
    @DisplayName("首次重算：写入 seller_scores 与 score_history")
    void firstRecalculateWritesScoreAndHistory() {
        ScoreResult result = scoreService.recalculate(WORKER, "评价提交");

        assertThat(result).isNotNull();
        // 14 条 5 星（同一买家只取最早 3 条）→ R=1.0，S=3/20=0.15
        assertThat(result.score()).isEqualTo(82.8);

        Double stored = jdbc.queryForObject(
                "SELECT score FROM seller_scores WHERE user_id = ?", Double.class, WORKER);
        assertThat(stored).isEqualTo(82.8);
        Integer history = jdbc.queryForObject(
                "SELECT COUNT(*) FROM score_history WHERE user_id = ?", Integer.class, WORKER);
        assertThat(history).isEqualTo(1);
    }

    @Test
    @DisplayName("重复重算：分数不变时不写 history")
    void unchangedScoreDoesNotWriteHistory() {
        scoreService.recalculate(WORKER, "第一次");
        scoreService.recalculate(WORKER, "第二次");
        Integer history = jdbc.queryForObject(
                "SELECT COUNT(*) FROM score_history WHERE user_id = ?", Integer.class, WORKER);
        assertThat(history).isEqualTo(1);
    }

    @Test
    @DisplayName("冻结卖家：跳过重算且不写分数")
    void frozenSellerIsSkipped() {
        scoreService.recalculate(WORKER, "初始化");
        jdbc.update("UPDATE seller_scores SET frozen = 1 WHERE user_id = ?", WORKER);

        ScoreResult result = scoreService.recalculate(WORKER, "冻结后");

        assertThat(result).isNull();
        Integer history = jdbc.queryForObject(
                "SELECT COUNT(*) FROM score_history WHERE user_id = ?", Integer.class, WORKER);
        assertThat(history).isEqualTo(1);
    }
}

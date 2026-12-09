package com.pms.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.pms.security.JwtTokenProvider;
import com.pms.security.UserPrincipal;
import com.pms.service.RankingConfig;
import com.pms.service.ScoreResult;
import com.pms.service.SellerScoreCalculator;
import com.pms.service.SellerStats;
import com.pms.service.SellerStatsService;
import java.time.LocalDateTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/**
 * 防刷集成测试：四种作弊手法是否被规则拦住。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@TestPropertySource(properties = "app.upload-dir=target/test-uploads")
class RankingCheatIntegrationTest {

    private static final long SELLER_A = 1001L;
    private static final long SELLER_B = 1002L;

    @Autowired private SellerStatsService statsService;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenProvider tokenProvider;

    @BeforeEach
    void setUp() {
        jdbc.update("INSERT IGNORE INTO sys_user (id, phone, password, real_name, user_type, staff_role, status, created_at) "
                + "VALUES (?, '13900001001', 'x', '卖家A', 'STAFF', 'WORKER', 'ACTIVE', ?)",
                SELLER_A, LocalDateTime.now().minusMonths(12));
        jdbc.update("INSERT IGNORE INTO sys_user (id, phone, password, real_name, user_type, staff_role, status, created_at) "
                + "VALUES (?, '13900001002', 'x', '卖家B', 'STAFF', 'WORKER', 'ACTIVE', ?)",
                SELLER_B, LocalDateTime.now().minusMonths(12));
    }

    private void insertUser(long id, LocalDateTime createdAt) {
        jdbc.update("INSERT IGNORE INTO sys_user (id, phone, password, real_name, user_type, status, created_at) "
                + "VALUES (?, ?, 'x', ?, 'RESIDENT', 'ACTIVE', ?)", id, "1390000" + id, "买家" + id, createdAt);
    }

    private long insertOrder(long buyerId, long workerId, LocalDateTime at) {
        jdbc.update("""
                INSERT INTO repair_order (house_id, creator_id, category, description, urgency, source,
                                          status, assignee_id, completed_at, created_at)
                VALUES (1, ?, 'WATER', '防刷测试', 'NORMAL', 'RESIDENT', 'COMPLETED', ?, ?, ?)
                """, buyerId, workerId, at, at.minusHours(2));
        return jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }

    private void insertReview(long orderId, long buyerId, long workerId, int rating, LocalDateTime at) {
        jdbc.update("""
                INSERT INTO repair_review (order_id, reviewer_id, worker_id, rating, content, created_at)
                VALUES (?, ?, ?, ?, '防刷测试评价', ?)
                """, orderId, buyerId, workerId, rating, at);
    }

    @Test
    @DisplayName("1) A、B 互刷 10 单：A 的成交只按最早 3 单计算")
    void mutualBrushingOnlyCountsThree() {
        LocalDateTime base = LocalDateTime.now().minusDays(30);
        for (int i = 0; i < 10; i++) {
            long o1 = insertOrder(SELLER_B, SELLER_A, base.plusDays(i));
            insertReview(o1, SELLER_B, SELLER_A, 5, base.plusDays(i).plusHours(1));
            long o2 = insertOrder(SELLER_A, SELLER_B, base.plusDays(i));
            insertReview(o2, SELLER_A, SELLER_B, 5, base.plusDays(i).plusHours(1));
        }

        SellerStats statsA = statsService.collect(SELLER_A);

        assertThat(statsA.dealCount()).isEqualTo(3);
        assertThat(statsA.reviewCount()).isEqualTo(3d);
        assertThat(statsA.weightedRatingSum()).isEqualTo(15d);
    }

    @Test
    @DisplayName("2) 卖家（物业员工）给自己下单：接口拒绝 403 + 1003")
    void sellerCannotOrderForSelf() throws Exception {
        String token = "Bearer " + tokenProvider.createToken(
                new UserPrincipal(SELLER_A, "13900001001", "STAFF", "WORKER"));

        mockMvc.perform(post("/api/repair-orders")
                        .header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"houseId":1,"category":"WATER","description":"自己给自己下单"}
                                """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));
    }

    @Test
    @DisplayName("3) 注册 1 天的新账号给 20 条好评：合计只按一半权重")
    void newBuyerReviewsCountHalf() {
        // 放开放开配对上限，单独验证"新买家半权重"
        jdbc.update("UPDATE ranking_config SET config_value = '100' WHERE config_key = 'anti_brush.pair_limit'");
        long newBuyer = 2001L;
        insertUser(newBuyer, LocalDateTime.now().minusDays(1));

        LocalDateTime base = LocalDateTime.now().minusHours(20);
        for (int i = 0; i < 20; i++) {
            long order = insertOrder(newBuyer, SELLER_A, base.plusMinutes(i));
            insertReview(order, newBuyer, SELLER_A, 5, base.plusMinutes(i).plusMinutes(10));
        }

        SellerStats stats = statsService.collect(SELLER_A);

        assertThat(stats.reviewCount()).isEqualTo(10d);
        assertThat(stats.weightedRatingSum()).isEqualTo(50d);
    }

    @Test
    @DisplayName("4) 3 次举报成立：处罚分 = 15")
    void threeUpheldReportsCostFifteen() {
        long buyer = 2002L;
        insertUser(buyer, LocalDateTime.now().minusMonths(6));
        LocalDateTime base = LocalDateTime.now().minusDays(10);
        for (int i = 0; i < 3; i++) {
            long order = insertOrder(buyer, SELLER_A, base.plusDays(i));
            jdbc.update("""
                    INSERT INTO repair_review (order_id, reviewer_id, worker_id, rating, content, created_at)
                    VALUES (?, ?, ?, 1, '差评', ?)
                    """, order, buyer, SELLER_A, base.plusDays(i));
            long review = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
            jdbc.update("INSERT INTO review_reports (review_id, reporter_id, reason, status) VALUES (?, ?, '恶意', 'UPHELD')",
                    review, buyer);
        }

        SellerStats stats = statsService.collect(SELLER_A);
        ScoreResult result = SellerScoreCalculator.calcScore(stats, RankingConfig.defaults());

        assertThat(stats.reportCount()).isEqualTo(3);
        assertThat(result.penalty()).isEqualTo(15.0);
        assertThat(result.detail()).containsEntry("reputation", 70.0);
    }
}

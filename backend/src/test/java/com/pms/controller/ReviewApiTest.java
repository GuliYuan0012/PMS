package com.pms.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.pms.security.JwtTokenProvider;
import com.pms.security.UserPrincipal;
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
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

/**
 * 评价接口测试：订单→工单，买家→报修住户，卖家→维修工。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@TestPropertySource(properties = "app.upload-dir=target/test-uploads")
class ReviewApiTest {

    private static final long RESIDENT_A = 701L;
    private static final long RESIDENT_B = 702L;
    private static final long WORKER = 801L;

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenProvider tokenProvider;
    @Autowired private JdbcTemplate jdbc;

    private String residentA;
    private String residentB;
    private long completedOrderId;

    @BeforeEach
    void setUp() {
        residentA = "Bearer " + tokenProvider.createToken(new UserPrincipal(RESIDENT_A, "7000001", "RESIDENT", null));
        residentB = "Bearer " + tokenProvider.createToken(new UserPrincipal(RESIDENT_B, "7000002", "RESIDENT", null));
        completedOrderId = insertOrder("COMPLETED");
    }

    private long insertOrder(String status) {
        jdbc.update("INSERT INTO repair_order (house_id, creator_id, category, description, urgency, source, status, assignee_id, created_at) "
                        + "VALUES (?,?,?,?,?,?,?,?,?)",
                1L, RESIDENT_A, "WATER", "评价用测试工单", "NORMAL", "RESIDENT", status, WORKER,
                LocalDateTime.now());
        return jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }

    private String body(String rating, String content) {
        return """
                {"rating":%s,"content":"%s"}
                """.formatted(rating, content);
    }

    // ---------- 正常 ----------

    @Test
    @DisplayName("评价：已完成的工单可以正常评价")
    void create_ok() throws Exception {
        mockMvc.perform(post("/api/repair-orders/" + completedOrderId + "/reviews")
                        .header("Authorization", residentA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("5", "师傅很专业，半小时就修好了")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.rating").value(5))
                .andExpect(jsonPath("$.data.workerId").value(WORKER));
    }

    @Test
    @DisplayName("评价后：reviewed 列表包含该工单、reviewable 列表不再包含")
    void reviewed_afterReview() throws Exception {
        mockMvc.perform(post("/api/repair-orders/" + completedOrderId + "/reviews")
                        .header("Authorization", residentA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("5", "评价后进入已评价")))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/repair-orders/reviewed").header("Authorization", residentA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data[?(@.id == " + completedOrderId + ")]").isNotEmpty());
        mockMvc.perform(get("/api/repair-orders/reviewable").header("Authorization", residentA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[?(@.id == " + completedOrderId + ")]").isEmpty());
    }

    // ---------- 参数错误 ----------

    @Test
    @DisplayName("评价：评分为 0 返回 40001")
    void create_ratingTooLow() throws Exception {
        mockMvc.perform(post("/api/repair-orders/" + completedOrderId + "/reviews")
                        .header("Authorization", residentA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("0", "差评")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
    }

    @Test
    @DisplayName("评价：评分为 6 返回 40001")
    void create_ratingTooHigh() throws Exception {
        mockMvc.perform(post("/api/repair-orders/" + completedOrderId + "/reviews")
                        .header("Authorization", residentA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("6", "好评")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
    }

    @Test
    @DisplayName("评价：内容超过 200 字返回 40001")
    void create_contentTooLong() throws Exception {
        String longText = "很".repeat(201);
        mockMvc.perform(post("/api/repair-orders/" + completedOrderId + "/reviews")
                        .header("Authorization", residentA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("5", longText)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
    }

    // ---------- 未登录 / 无权限 ----------

    @Test
    @DisplayName("评价：未登录返回 401 + 1002")
    void create_anonymous() throws Exception {
        mockMvc.perform(post("/api/repair-orders/" + completedOrderId + "/reviews")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("5", "匿名")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(1002));
    }

    @Test
    @DisplayName("评价：非报修人评价他人订单返回 403 + 1003")
    void create_notOwner() throws Exception {
        mockMvc.perform(post("/api/repair-orders/" + completedOrderId + "/reviews")
                        .header("Authorization", residentB)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("5", "我要评价别人的单")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));
    }

    // ---------- 状态不允许 ----------

    @Test
    @DisplayName("评价：工单未完成返回 409 + 2001")
    void create_orderNotCompleted() throws Exception {
        long pending = insertOrder("PENDING");
        mockMvc.perform(post("/api/repair-orders/" + pending + "/reviews")
                        .header("Authorization", residentA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("5", "还没修完就评")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(2001));
    }

    @Test
    @DisplayName("评价：同一工单重复评价返回 409 + 40901")
    void create_duplicate() throws Exception {
        mockMvc.perform(post("/api/repair-orders/" + completedOrderId + "/reviews")
                        .header("Authorization", residentA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("5", "第一次")))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/repair-orders/" + completedOrderId + "/reviews")
                        .header("Authorization", residentA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("4", "第二次")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40901));
    }

    // ---------- 公开列表 ----------

    @Test
    @DisplayName("评价列表：不登录也能按维修工分页查询")
    void listByWorker_public() throws Exception {
        mockMvc.perform(post("/api/repair-orders/" + completedOrderId + "/reviews")
                        .header("Authorization", residentA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("4", "还不错")))
                .andExpect(status().isOk());

        MvcResult result = mockMvc.perform(get("/api/workers/" + WORKER + "/reviews")
                        .param("page", "1").param("pageSize", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.list").isArray())
                .andExpect(jsonPath("$.data.page").value(1))
                .andReturn();
        org.assertj.core.api.Assertions.assertThat(
                result.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8))
                .contains("\"rating\":4");
    }

    // ---------- 待评价列表 ----------

    @Test
    @DisplayName("待评价列表：已完成且未评价的工单出现，评价后移除")
    void reviewableList() throws Exception {
        mockMvc.perform(get("/api/repair-orders/reviewable").header("Authorization", residentA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data[*].id").value(org.hamcrest.Matchers.hasItem((int) completedOrderId)));

        mockMvc.perform(post("/api/repair-orders/" + completedOrderId + "/reviews")
                        .header("Authorization", residentA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("5", "待评价列表测试")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        mockMvc.perform(get("/api/repair-orders/reviewable").header("Authorization", residentA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data[*].id").value(org.hamcrest.Matchers.not(org.hamcrest.Matchers.hasItem((int) completedOrderId))));
    }
}

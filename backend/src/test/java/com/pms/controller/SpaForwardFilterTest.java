package com.pms.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/** SPA 兜底：前端路由转发到 index.html，且不能吃掉 API 请求。 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SpaForwardFilterTest {

    @Autowired private MockMvc mockMvc;

    @Test
    @DisplayName("GET /api/health 仍返回 JSON，未被 SPA 兜底拦截")
    void apiNotIntercepted() throws Exception {
        mockMvc.perform(get("/api/health"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("application/json"))
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(forwardedUrl(null));
    }

    @Test
    @DisplayName("GET /orders 转发到 index.html，刷新不 404")
    void spaRouteForwardsToIndex() throws Exception {
        mockMvc.perform(get("/orders"))
                .andExpect(status().isOk())
                .andExpect(forwardedUrl("/index.html"));
    }
}
package com.pms.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.pms.security.JwtTokenProvider;
import com.pms.security.UserPrincipal;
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

/** 公告：草稿/发布/撤回可见性、按楼栋范围、阅读记录、越权。 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@TestPropertySource(properties = "app.upload-dir=target/test-uploads")
class NoticeApiTest {

    private static final long STAFF_ID = 9070L;
    private static final long RESIDENT_A = 9071L;   // 住 A 栋
    private static final long RESIDENT_B = 9072L;   // 住 B 栋

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenProvider tokenProvider;
    @Autowired private JdbcTemplate jdbc;

    private String staffToken;
    private String tokenA;
    private String tokenB;

    @BeforeEach
    void setUp() {
        jdbc.update("INSERT IGNORE INTO permissions (code, module, action, description) VALUES "
                + "('notice:read','notice','read','看公告'),('notice:publish','notice','publish','发布公告')");
        jdbc.update("INSERT IGNORE INTO role_permissions (role, permission_code) VALUES "
                + "('RESIDENT','notice:read'),('STAFF','notice:read'),('STAFF','notice:publish')");

        // 两栋楼 + 两个住户
        jdbc.update("INSERT IGNORE INTO project (id, name, address, area, building_count, status) "
                + "VALUES (9201,'公告测试小区','测试路',1000,2,'ENABLED')");
        jdbc.update("INSERT IGNORE INTO building (id, project_id, name, floor_count, unit_count) "
                + "VALUES (9201, 9201, 'A栋', 2, 1), (9202, 9201, 'B栋', 2, 1)");
        jdbc.update("INSERT IGNORE INTO house (id, project_id, building_no, unit_no, room_no, area, status) "
                + "VALUES (9201, 9201, 'A栋', '1', '101', 90, 'OCCUPIED'), "
                + "       (9202, 9201, 'B栋', '1', '101', 90, 'OCCUPIED')");
        jdbc.update("INSERT IGNORE INTO resident (house_id, user_id, role, status, start_date) "
                + "VALUES (9201, ?, 'OWNER', 'ACTIVE', '2025-01-01'), "
                + "       (9202, ?, 'OWNER', 'ACTIVE', '2025-01-01')", RESIDENT_A, RESIDENT_B);

        staffToken = bearer(STAFF_ID, "STAFF", "MANAGER");
        tokenA = bearer(RESIDENT_A, "RESIDENT", null);
        tokenB = bearer(RESIDENT_B, "RESIDENT", null);
    }

    private String bearer(long id, String role, String staffRole) {
        return "Bearer " + tokenProvider.createToken(
                new UserPrincipal(id, "1390000" + id, role, staffRole));
    }

    private static final String ALL_BODY = """
            {"title":"停水通知","content":"明日 9:00-12:00 停水","scopeType":"ALL","status":"DRAFT"}
            """;

    @Test
    @DisplayName("草稿对住户不可见；发布后可见；撤回后又不可见")
    void draftPublishRevokeVisibility() throws Exception {
        String body = mockMvc.perform(post("/api/admin/notices").header("Authorization", staffToken)
                        .contentType(MediaType.APPLICATION_JSON).content(ALL_BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("DRAFT"))
                .andReturn().getResponse().getContentAsString();
        long id = Long.parseLong(body.replaceAll(".*\"id\":(\\d+).*", "$1"));

        // 草稿：住户看不到
        mockMvc.perform(get("/api/notices").header("Authorization", tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(0));

        // 发布
        mockMvc.perform(post("/api/admin/notices/" + id + "/publish").header("Authorization", staffToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("PUBLISHED"));

        mockMvc.perform(get("/api/notices").header("Authorization", tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1));

        // 撤回
        mockMvc.perform(post("/api/admin/notices/" + id + "/revoke").header("Authorization", staffToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("REVOKED"));

        mockMvc.perform(get("/api/notices").header("Authorization", tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(0));

        // 已撤回公告详情应 404
        mockMvc.perform(get("/api/notices/" + id).header("Authorization", tokenA))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("按楼栋发布：仅该楼栋住户可见")
    void buildingScopeVisibility() throws Exception {
        String body = """
                {"title":"A栋电梯检修","content":"仅 A 栋","scopeType":"BUILDING","scopeValue":"A栋","status":"PUBLISHED"}
                """;
        mockMvc.perform(post("/api/admin/notices").header("Authorization", staffToken)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/notices").header("Authorization", tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1));

        mockMvc.perform(get("/api/notices").header("Authorization", tokenB))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(0));
    }

    @Test
    @DisplayName("查看详情自动记录阅读；管理端可查看阅读明细")
    void detailRecordsRead() throws Exception {
        String body = """
                {"title":"物业费催缴","content":"请及时缴费","scopeType":"ALL","status":"PUBLISHED"}
                """;
        String created = mockMvc.perform(post("/api/admin/notices").header("Authorization", staffToken)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        long id = Long.parseLong(created.replaceAll(".*\"id\":(\\d+).*", "$1"));

        mockMvc.perform(get("/api/notices/" + id).header("Authorization", tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.title").value("物业费催缴"));

        Integer reads = jdbc.queryForObject(
                "select count(*) from notice_read where notice_id = ? and user_id = ?",
                Integer.class, id, RESIDENT_A);
        org.assertj.core.api.Assertions.assertThat(reads).isEqualTo(1);

        mockMvc.perform(get("/api/admin/notices/" + id + "/reads").header("Authorization", staffToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].user_id").value(RESIDENT_A));
    }

    @Test
    @DisplayName("住户调用发布接口 → 403 / 1003")
    void residentCannotPublish() throws Exception {
        mockMvc.perform(post("/api/admin/notices").header("Authorization", tokenA)
                        .contentType(MediaType.APPLICATION_JSON).content(ALL_BODY))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));
    }

    @Test
    @DisplayName("管理端按状态筛选公告")
    void adminListFiltersByStatus() throws Exception {
        String body = """
                {"title":"待发布公告","content":"内容","scopeType":"ALL","status":"DRAFT"}
                """;
        mockMvc.perform(post("/api/admin/notices").header("Authorization", staffToken)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/admin/notices?status=DRAFT").header("Authorization", staffToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.list[0].title").value("待发布公告"));
    }
}

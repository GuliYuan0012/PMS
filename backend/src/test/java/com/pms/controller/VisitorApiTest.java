package com.pms.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.pms.security.JwtTokenProvider;
import com.pms.security.UserPrincipal;
import com.pms.service.VisitorService;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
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

/** 访客预约：发起、重复校验、审核、核验、过期、越权。 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@TestPropertySource(properties = "app.upload-dir=target/test-uploads")
class VisitorApiTest {

    private static final long OWNER = 9311L;
    private static final long OTHER = 9312L;
    private static final long STAFF = 9320L;
    private static final long HOUSE = 9301L;

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenProvider tokenProvider;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private VisitorService visitorService;

    private String ownerToken;
    private String otherToken;
    private String staffToken;

    @BeforeEach
    void setUp() {
        jdbc.update("INSERT IGNORE INTO permissions (code, module, action, description) VALUES "
                + "('visitor:register','visitor','register','登记访客'),"
                + "('visitor:read','visitor','read','查看访客'),"
                + "('visitor:verify','visitor','verify','审核与核验访客')");
        jdbc.update("INSERT IGNORE INTO role_permissions (role, permission_code) VALUES "
                + "('RESIDENT','visitor:register'),('RESIDENT','visitor:read'),"
                + "('STAFF','visitor:read'),('STAFF','visitor:verify')");
        jdbc.update("INSERT IGNORE INTO house (id, building_no, unit_no, room_no, area, status) "
                + "VALUES (9301,'访客测试栋','1','101',90,'OCCUPIED'), (9302,'访客测试栋','1','102',90,'OCCUPIED')");
        jdbc.update("INSERT IGNORE INTO resident (house_id, user_id, role, status, start_date) "
                + "VALUES (9301, ?, 'OWNER', 'ACTIVE', '2025-01-01')", OWNER);

        ownerToken = bearer(OWNER, "RESIDENT", null);
        otherToken = bearer(OTHER, "RESIDENT", null);
        staffToken = bearer(STAFF, "STAFF", "MANAGER");
    }

    private String bearer(long id, String role, String staffRole) {
        return "Bearer " + tokenProvider.createToken(new UserPrincipal(id, "1390000" + id, role, staffRole));
    }

    private String visitAtText(int plusHours) {
        return LocalDateTime.now().plusHours(plusHours).withMinute(0).withSecond(0).withNano(0)
                .format(DateTimeFormatter.ISO_LOCAL_DATE_TIME);
    }

    private String registerBody(String phone, int plusHours) {
        return "{\"houseId\":9301,\"visitorName\":\"访客张三\",\"visitorPhone\":\"" + phone
                + "\",\"visitAt\":\"" + visitAtText(plusHours) + "\"}";
    }

    private long createVisitor(String token, String phone, int plusHours) throws Exception {
        MvcResult r = mockMvc.perform(post("/api/visitors").header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON).content(registerBody(phone, plusHours)))
                .andExpect(status().isOk())
                .andReturn();
        String body = r.getResponse().getContentAsString();
        return Long.parseLong(body.replaceAll(".*\"id\":(\\d+).*", "$1"));
    }

    @Test
    @DisplayName("业主发起预约：生成 6 位数字预约码，状态 REGISTERED")
    void registerOk() throws Exception {
        mockMvc.perform(post("/api/visitors").header("Authorization", ownerToken)
                        .contentType(MediaType.APPLICATION_JSON).content(registerBody("13800138000", 2)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("REGISTERED"))
                .andExpect(jsonPath("$.data.pass_code").value(org.hamcrest.Matchers.matchesPattern("\\d{6}")));
    }

    @Test
    @DisplayName("为他人房屋预约 → 403 / 1003")
    void registerOtherHouseForbidden() throws Exception {
        mockMvc.perform(post("/api/visitors").header("Authorization", otherToken)
                        .contentType(MediaType.APPLICATION_JSON).content(registerBody("13800138001", 2)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));
    }

    @Test
    @DisplayName("同一访客同一时间段重复预约同一房屋 → 409 / 40902")
    void duplicateAppointmentRejected() throws Exception {
        createVisitor(ownerToken, "13800138002", 2);

        mockMvc.perform(post("/api/visitors").header("Authorization", ownerToken)
                        .contentType(MediaType.APPLICATION_JSON).content(registerBody("13800138002", 2)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40902));
    }

    @Test
    @DisplayName("审核通过 → 核验放行；未审核核验返回 409 / 2001；重复核验被拒")
    void approveThenVerify() throws Exception {
        long id = createVisitor(ownerToken, "13800138003", 2);
        String code = jdbc.queryForObject("select pass_code from visitor where id = ?", String.class, id);

        // 未审核先核验 → 409/2001
        mockMvc.perform(post("/api/admin/visitors/verify").header("Authorization", staffToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"passCode\":\"" + code + "\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(2001));

        mockMvc.perform(post("/api/admin/visitors/" + id + "/approve").header("Authorization", staffToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("APPROVED"));

        mockMvc.perform(post("/api/admin/visitors/verify").header("Authorization", staffToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"passCode\":\"" + code + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("ENTERED"));

        mockMvc.perform(post("/api/admin/visitors/verify").header("Authorization", staffToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"passCode\":\"" + code + "\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(2001));
    }

    @Test
    @DisplayName("审核拒绝后核验 → 409/2001（统一非法流转码）；无效预约码 → 404")
    void rejectBlocksVerify() throws Exception {
        long id = createVisitor(ownerToken, "13800138004", 2);
        String code = jdbc.queryForObject("select pass_code from visitor where id = ?", String.class, id);

        mockMvc.perform(post("/api/admin/visitors/" + id + "/reject").header("Authorization", staffToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("REJECTED"));

        mockMvc.perform(post("/api/admin/visitors/verify").header("Authorization", staffToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"passCode\":\"" + code + "\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(2001));

        mockMvc.perform(post("/api/admin/visitors/verify").header("Authorization", staffToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"passCode\":\"000000\"}"))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("过期任务：超过到访时间 2 小时仍未到访的预约置为 EXPIRED")
    void expireOverdueJob() throws Exception {
        long id = createVisitor(ownerToken, "13800138005", 2);
        mockMvc.perform(post("/api/admin/visitors/" + id + "/approve").header("Authorization", staffToken))
                .andExpect(status().isOk());

        jdbc.update("update visitor set visit_at = date_sub(now(), interval 3 hour) where id = ?", id);
        visitorService.expireOverdue();

        String status = jdbc.queryForObject("select status from visitor where id = ?", String.class, id);
        org.assertj.core.api.Assertions.assertThat(status).isEqualTo("EXPIRED");
    }

    @Test
    @DisplayName("住户查看自己的访客记录；住户调用管理端列表 → 403")
    void myListAndForbidden() throws Exception {
        createVisitor(ownerToken, "13800138006", 2);

        mockMvc.perform(get("/api/visitors/my").header("Authorization", ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.list[0].visitor_phone").value("138****8006"));

        mockMvc.perform(get("/api/admin/visitors").param("keyword", "13800138006").header("Authorization", staffToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.list[0].visitor_phone").value("138****8006"));

        mockMvc.perform(get("/api/admin/visitors").header("Authorization", ownerToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));
    }
}

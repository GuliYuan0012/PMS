package com.pms.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.pms.security.JwtTokenProvider;
import com.pms.security.UserPrincipal;
import java.util.Map;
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

/** 写操作审计覆盖：注册、登录、工单创建；手机号脱敏。 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@TestPropertySource(properties = "app.upload-dir=target/test-uploads")
class AuditLogApiTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenProvider tokenProvider;
    @Autowired private JdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        jdbc.update("INSERT IGNORE INTO permissions (code, module, action, description) VALUES "
                + "('order:submit','order','submit','提交报修')");
        jdbc.update("INSERT IGNORE INTO role_permissions (role, permission_code) VALUES ('RESIDENT','order:submit')");
    }

    @Test
    @DisplayName("注册/登录写审计，且手机号已脱敏")
    void registerAndLoginAuditedWithMaskedPhone() throws Exception {
        String phone = "139" + String.format("%08d", System.nanoTime() % 100000000);
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"" + phone + "\",\"realName\":\"审计用户\",\"password\":\"abc12345\"}"))
                .andExpect(status().isOk());

        Long userId = jdbc.queryForObject("select id from sys_user where phone = ?", Long.class, phone);
        Map<String, Object> reg = jdbc.queryForMap(
                "select detail_json from audit_logs where action = 'USER_REGISTER' and target = ? order by id desc limit 1",
                "sys_user:" + userId);
        String detail = String.valueOf(reg.get("detail_json"));
        assertThat(detail).contains("139****").doesNotContain(phone);

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"" + phone + "\",\"password\":\"abc12345\"}"))
                .andExpect(status().isOk());

        Map<String, Object> login = jdbc.queryForMap(
                "select detail_json from audit_logs where action = 'LOGIN_SUCCESS' and target = ? order by id desc limit 1",
                "sys_user:" + userId);
        assertThat(String.valueOf(login.get("detail_json"))).contains("139****").doesNotContain(phone);
    }

    @Test
    @DisplayName("提交工单写审计（ORDER_CREATE）")
    void orderCreateAudited() throws Exception {
        jdbc.update("INSERT IGNORE INTO house (id, building_no, unit_no, room_no, area, status) "
                + "VALUES (9601,'审计栋','1','101',90,'OCCUPIED')");
        jdbc.update("INSERT IGNORE INTO resident (house_id, user_id, role, status, start_date) "
                + "VALUES (9601, 9611, 'OWNER', 'ACTIVE', '2025-01-01')");
        String token = "Bearer " + tokenProvider.createToken(
                new UserPrincipal(9611L, "13900009611", "RESIDENT", null));

        mockMvc.perform(post("/api/repair-orders").header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"houseId\":9601,\"category\":\"WATER\",\"description\":\"水管漏水\",\"urgency\":\"NORMAL\"}"))
                .andExpect(status().isOk());

        Integer audited = jdbc.queryForObject(
                "select count(*) from audit_logs where action = 'ORDER_CREATE' and actor_id = 9611", Integer.class);
        assertThat(audited).isEqualTo(1);
    }
}

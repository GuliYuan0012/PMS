package com.pms.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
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

/** 基础数据：房屋、住户绑定、费用项。 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@TestPropertySource(properties = "app.upload-dir=target/test-uploads")
class BasicDataApiTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenProvider tokenProvider;
    @Autowired private JdbcTemplate jdbc;

    private String admin;
    private String resident;

    @BeforeEach
    void setUp() {
        jdbc.update("INSERT IGNORE INTO permissions (code, module, action, description) VALUES "
                + "('house:read','house','read','查看房屋'),('house:manage','house','manage','管理房屋'),"
                + "('resident:read','resident','read','查看住户'),('resident:manage','resident','manage','管理住户'),"
                + "('fee:read','fee','read','查看费用项'),('fee:manage','fee','manage','管理费用项')");
        jdbc.update("INSERT IGNORE INTO role_permissions (role, permission_code) VALUES "
                + "('ADMIN','house:read'),('ADMIN','house:manage'),('ADMIN','resident:read'),"
                + "('ADMIN','resident:manage'),('ADMIN','fee:read'),('ADMIN','fee:manage')");
        jdbc.update("INSERT IGNORE INTO sys_user (id, phone, password, real_name, user_type, status, created_at) "
                + "VALUES (810,'13900008810','x','绑定测试用户','RESIDENT','ACTIVE',NOW())");
        admin = "Bearer " + tokenProvider.createToken(new UserPrincipal(9030L, "13900009030", "ADMIN", null));
        resident = "Bearer " + tokenProvider.createToken(new UserPrincipal(810L, "13900008810", "RESIDENT", null));
    }

    @Test
    @DisplayName("新建房屋 → 列表可见")
    void createAndListHouse() throws Exception {
        mockMvc.perform(post("/api/admin/houses")
                        .header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"buildingNo\":\"9\",\"unitNo\":\"2\",\"roomNo\":\"902\",\"area\":88.5}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        mockMvc.perform(get("/api/admin/houses?keyword=902").header("Authorization", admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.list[0].room_no").value("902"));
    }

    @Test
    @DisplayName("绑定住户 → 可查询 → 解绑成功")
    void bindAndUnbind() throws Exception {
        mockMvc.perform(post("/api/admin/houses")
                        .header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"buildingNo\":\"9\",\"unitNo\":\"3\",\"roomNo\":\"903\",\"area\":90}"))
                .andExpect(status().isOk());
        Long houseId = jdbc.queryForObject("select id from house where room_no = '903'", Long.class);

        mockMvc.perform(post("/api/admin/houses/" + houseId + "/residents")
                        .header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\":810,\"role\":\"OWNER\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        mockMvc.perform(get("/api/admin/houses/" + houseId + "/residents").header("Authorization", admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].role").value("OWNER"));

        Long residentId = jdbc.queryForObject("select id from resident where house_id = ? and user_id = 810", Long.class, houseId);
        mockMvc.perform(delete("/api/admin/houses/" + houseId + "/residents/" + residentId)
                        .header("Authorization", admin))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("新建费用项 → 列表可见")
    void createFeeItem() throws Exception {
        mockMvc.perform(post("/api/admin/fee-items")
                        .header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"停车费\",\"chargeType\":\"FIXED\",\"unitPriceFen\":15000}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        mockMvc.perform(get("/api/admin/fee-items").header("Authorization", admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isArray());
    }

    @Test
    @DisplayName("住户访问基础数据 → 403 / 1003")
    void residentForbidden() throws Exception {
        mockMvc.perform(get("/api/admin/houses").header("Authorization", resident))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));
    }
}
package com.pms.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/** 数据范围：物业员工按所属小区过滤，超管看全部。 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@TestPropertySource(properties = "app.upload-dir=target/test-uploads")
class DataScopeApiTest {

    private static final long PROJECT_A = 9501L;
    private static final long PROJECT_B = 9502L;
    private static final long STAFF_ID = 9505L;
    private static final long ADMIN_ID = 9506L;

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenProvider tokenProvider;
    @Autowired private JdbcTemplate jdbc;

    private String staffToken;
    private String adminToken;

    @BeforeEach
    void setUp() {
        jdbc.update("INSERT IGNORE INTO role_permissions (role, permission_code) VALUES ('STAFF','house:read')");
        jdbc.update("INSERT IGNORE INTO project (id, name, address, area, building_count, status) VALUES "
                + "(9501,'范围小区A','A路',1000,1,'ENABLED'), (9502,'范围小区B','B路',1000,1,'ENABLED')");
        jdbc.update("INSERT IGNORE INTO house (id, project_id, building_no, unit_no, room_no, area, status) VALUES "
                + "(9501, 9501, 'A1', '1', '101', 90, 'OCCUPIED'), (9502, 9502, 'B1', '1', '101', 90, 'OCCUPIED')");
        jdbc.update("INSERT IGNORE INTO sys_user (id, phone, password, real_name, user_type, staff_role, status, project_id, created_at) "
                + "VALUES (?, '13900009505', 'x', '范围测试员工', 'STAFF', 'MANAGER', 'ACTIVE', ?, NOW())", STAFF_ID, PROJECT_A);
        jdbc.update("INSERT IGNORE INTO sys_user (id, phone, password, real_name, user_type, status, created_at) "
                + "VALUES (?, '13900009506', 'x', '范围测试超管', 'ADMIN', 'ACTIVE', NOW())", ADMIN_ID);

        // 两个小区各一条访客预约
        jdbc.update("""
                INSERT INTO visitor (id, house_id, visitor_name, visitor_phone, pass_code, visit_at, status)
                VALUES (9501, 9501, 'A小区访客', '13800009501', '950101', '2027-01-01 10:00:00', 'APPROVED'),
                       (9502, 9502, 'B小区访客', '13800009502', '950102', '2027-01-01 10:00:00', 'APPROVED')
                """);

        staffToken = "Bearer " + tokenProvider.createToken(
                new UserPrincipal(STAFF_ID, "13900009505", "STAFF", "MANAGER"));
        adminToken = "Bearer " + tokenProvider.createToken(
                new UserPrincipal(ADMIN_ID, "13900009506", "ADMIN", null));
    }

    @Test
    @DisplayName("员工只能看到本小区访客；超管可看全部")
    void staffVisitorScope() throws Exception {
        mockMvc.perform(get("/api/admin/visitors").header("Authorization", staffToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.list[0].visitor_name").value("A小区访客"));

        mockMvc.perform(get("/api/admin/visitors").header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(2));
    }

    @Test
    @DisplayName("员工请求其它小区参数也会被收敛到本小区；超管按请求值查询")
    void staffDashboardScopeForced() throws Exception {
        // 请求 B 小区，但员工属于 A 小区 → 仍按 A 小区统计（A 小区无工单/评价 → 完成率 0）
        mockMvc.perform(get("/api/admin/dashboard/overview")
                        .param("projectId", String.valueOf(PROJECT_B))
                        .param("startDate", "2027-01-01")
                        .param("endDate", "2027-12-31")
                        .header("Authorization", staffToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.range.projectId").value(PROJECT_A));

        mockMvc.perform(get("/api/admin/dashboard/overview")
                        .param("projectId", String.valueOf(PROJECT_B))
                        .header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.range.projectId").value(PROJECT_B));
    }

    @Test
    @DisplayName("员工查看基础数据房屋列表只返回本小区房屋")
    void staffHouseListScope() throws Exception {
        mockMvc.perform(get("/api/admin/houses").header("Authorization", staffToken))
                .andExpect(status().isOk());
        // 员工所属小区 A 的房屋数应 <= 1（该测试库内 A 小区仅建了这一套）
        mockMvc.perform(get("/api/admin/houses").header("Authorization", staffToken))
                .andExpect(jsonPath("$.data.total").value(1));
    }
}

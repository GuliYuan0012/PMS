package com.pms.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.pms.security.DataScope;
import com.pms.security.DataScopeContext;
import com.pms.security.JwtTokenProvider;
import com.pms.security.UserPrincipal;
import com.pms.service.ConfigService;
import org.junit.jupiter.api.AfterEach;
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

/** 统一数据范围：@DataScope + 拦截器 + DataScopeService 统一入口；超管是否过滤显式可配置。 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@TestPropertySource(properties = "app.upload-dir=target/test-uploads")
class DataScopeAdminFilterApiTest {

    private static final long PROJECT_A = 12501L;
    private static final long PROJECT_B = 12502L;
    private static final long ADMIN_ID = 12506L;

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenProvider tokenProvider;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ConfigService configService;

    private String adminToken;

    @BeforeEach
    void setUp() {
        jdbc.update("INSERT IGNORE INTO role_permissions (role, permission_code) VALUES "
                + "('ADMIN','visitor:read'),('ADMIN','role:assign')");
        jdbc.update("INSERT IGNORE INTO project (id, name, address, area, building_count, status) VALUES "
                + "(12501,'超管范围A','A路',1000,1,'ENABLED'), (12502,'超管范围B','B路',1000,1,'ENABLED')");
        jdbc.update("INSERT IGNORE INTO house (id, project_id, building_no, unit_no, room_no, area, status) VALUES "
                + "(12501,12501,'A1','1','101',90,'OCCUPIED'), (12502,12502,'B1','1','101',90,'OCCUPIED')");
        jdbc.update("INSERT IGNORE INTO sys_user (id, phone, password, real_name, user_type, status, project_id, created_at) "
                + "VALUES (?, '13900012506', 'x', '超管范围测试', 'ADMIN', 'ACTIVE', ?, NOW())", ADMIN_ID, PROJECT_A);
        jdbc.update("""
                INSERT INTO visitor (id, house_id, visitor_name, visitor_phone, pass_code, visit_at, status)
                VALUES (12501, 12501, 'A小区访客', '13800012501', '125101', '2027-01-01 10:00:00', 'APPROVED'),
                       (12502, 12502, 'B小区访客', '13800012502', '125102', '2027-01-01 10:00:00', 'APPROVED')
                """);
        adminToken = "Bearer " + tokenProvider.createToken(
                new UserPrincipal(ADMIN_ID, "13900012506", "ADMIN", null));
    }

    @AfterEach
    void restoreConfig() {
        jdbc.update("UPDATE sys_config SET config_value = 'false' WHERE config_key = 'security.datascope.admin-filtered'");
        configService.reloadAll();
    }

    private void setAdminFiltered(boolean filtered) {
        jdbc.update("UPDATE sys_config SET config_value = ? WHERE config_key = 'security.datascope.admin-filtered'",
                filtered ? "true" : "false");
        configService.reloadAll();
    }

    @Test
    @DisplayName("超管默认不过滤（看全部）；可按请求 projectId 查询")
    void adminDefaultUnfiltered() throws Exception {
        mockMvc.perform(get("/api/admin/visitors").header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(2));
        // 访客列表接口不接收 projectId 参数；超管默认不过滤，仍看全部
        mockMvc.perform(get("/api/admin/visitors").param("projectId", String.valueOf(PROJECT_B))
                        .header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(2));
    }

    @Test
    @DisplayName("超管过滤开启：按 sys_user.project_id 强制隔离，请求其它小区也被收敛")
    void adminFilteredForcedToOwnProject() throws Exception {
        setAdminFiltered(true);
        mockMvc.perform(get("/api/admin/visitors").header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.list[0].visitor_name").value("A小区访客"));
        mockMvc.perform(get("/api/admin/visitors").param("projectId", String.valueOf(PROJECT_B))
                        .header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.list[0].visitor_name").value("A小区访客"));

        mockMvc.perform(get("/api/admin/permissions").header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.dataScope.adminFiltered").value(true))
                .andExpect(jsonPath("$.data.dataScope.adminScope").value("OWN_PROJECT_IF_BOUND"));
    }

    @Test
    @DisplayName("关闭超管过滤后恢复看全部；@DataScope 注解与拦截器上下文请求后清理")
    void toggleOffAndContextCleanup() throws Exception {
        setAdminFiltered(true);
        setAdminFiltered(false);
        mockMvc.perform(get("/api/admin/visitors").header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(2));
        assertThat(VisitorController.class.isAnnotationPresent(DataScope.class)).isTrue();
        assertThat(DataScopeContext.get()).isNull();
    }
}

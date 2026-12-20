package com.pms.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.pms.common.BizException;
import com.pms.security.JwtTokenProvider;
import com.pms.security.UserPrincipal;
import com.pms.service.FlowEngine;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/** 权限合并兼容映射 + 状态机操作角色对接权限点 + 权限矩阵输出。 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = "app.upload-dir=target/test-uploads")
@Transactional
class PermissionMatrixApiTest {

    private static final long ADMIN = 12406L;

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenProvider tokenProvider;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private FlowEngine flowEngine;

    private String adminToken;

    @BeforeEach
    void setUp() {
        jdbc.update("INSERT IGNORE INTO permissions (code, module, action, description) VALUES "
                + "('role:assign','role','assign','配置角色权限'),('system:audit','system','audit','审计日志'),"
                + "('loginlog:read','loginlog','read','登录日志'),('loginlog:export','loginlog','export','登录日志导出'),"
                + "('finance:read','finance','read','查看报表'),('finance:export','finance','export','导出报表'),"
                + "('report:export','report','export','导出月度收缴报表'),('config:read','config','read','查看配置'),('order:submit','order','submit','提交报修')");
        jdbc.update("INSERT IGNORE INTO role_permissions (role, permission_code) VALUES "
                + "('ADMIN','role:assign'),('ADMIN','system:audit'),('ADMIN','loginlog:read'),('ADMIN','loginlog:export'),"
                + "('ADMIN','finance:read'),('ADMIN','finance:export'),('ADMIN','config:read')");
        adminToken = bearer(ADMIN, "ADMIN", null);
    }

    private String bearer(long id, String role, String staffRole) {
        return "Bearer " + tokenProvider.createToken(new UserPrincipal(id, "1390000" + id, role, staffRole));
    }

    @Test
    @DisplayName("矩阵：输出权限点清单、合并映射（旧 code 保留）与数据范围配置")
    void matrixIncludesAliasesAndDataScope() throws Exception {
        mockMvc.perform(get("/api/admin/permissions").header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.aliases.length()").value(3))
                .andExpect(jsonPath("$.data.aliases[?(@.alias_code == 'report:export')].canonical_code")
                        .value(org.hamcrest.Matchers.hasItem("finance:export")))
                .andExpect(jsonPath("$.data.aliases[?(@.alias_code == 'loginlog:read')].canonical_code")
                        .value(org.hamcrest.Matchers.hasItem("system:audit")))
                .andExpect(jsonPath("$.data.aliases[?(@.alias_code == 'loginlog:export')].canonical_code")
                        .value(org.hamcrest.Matchers.hasItem("system:audit")))
                .andExpect(jsonPath("$.data.dataScope.adminFiltered").value(false))
                .andExpect(jsonPath("$.data.dataScope.staffScope").value("OWN_PROJECT"))
                .andExpect(jsonPath("$.data.dataScope.residentScope").value("OWN_DATA"))
                .andExpect(jsonPath("$.data.effectiveGranted.ADMIN")
                        .value(org.hamcrest.Matchers.hasItem("system:audit")))
                .andExpect(jsonPath("$.data.effectiveGranted.ADMIN")
                        .value(org.hamcrest.Matchers.hasItem("loginlog:read")));

        // 约束：不删被角色引用的旧权限点（report:export / loginlog:* 仍存在且被角色引用）
        Integer oldPerms = jdbc.queryForObject(
                "SELECT COUNT(*) FROM permissions WHERE code IN ('report:export','loginlog:read','loginlog:export')",
                Integer.class);
        assertThat(oldPerms).isEqualTo(3);
        Integer oldRefs = jdbc.queryForObject(
                "SELECT COUNT(*) FROM role_permissions WHERE permission_code IN ('report:export','loginlog:read','loginlog:export')",
                Integer.class);
        assertThat(oldRefs).isGreaterThanOrEqualTo(1);
    }

    @Test
    @DisplayName("旧 code 兼容：角色只授予规范 code 时，旧 @PreAuthorize 仍生效（双向别名展开）")
    void legacyCodeCompatibility() throws Exception {
        // 规范 system:audit → 旧 loginlog:read/loginlog:export 自动展开
        jdbc.update("DELETE FROM role_permissions WHERE role = 'ADMIN' AND permission_code IN ('loginlog:read','loginlog:export')");
        jdbc.update("INSERT IGNORE INTO role_permissions (role, permission_code) VALUES ('ADMIN','system:audit')");
        mockMvc.perform(get("/api/admin/login-logs").header("Authorization", adminToken))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/admin/login-logs/export").header("Authorization", adminToken))
                .andExpect(status().isOk());

        // 旧 report:export → 规范 finance:export 自动展开（删除 finance:export 只留旧 code）
        jdbc.update("INSERT IGNORE INTO role_permissions (role, permission_code) VALUES ('ADMIN','report:export')");
        jdbc.update("DELETE FROM role_permissions WHERE role = 'ADMIN' AND permission_code = 'finance:export'");
        mockMvc.perform(get("/api/admin/finance/report/export").header("Authorization", adminToken))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("角色权限更新：提交旧 alias code 自动归一到规范 code")
    void updateRoleNormalizesAlias() throws Exception {
        mockMvc.perform(put("/api/admin/permissions/STAFF").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"codes\":[\"report:export\",\"order:submit\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.STAFF.length()").value(2))
                .andExpect(jsonPath("$.data.STAFF").value(org.hamcrest.Matchers.hasItem("finance:export")))
                .andExpect(jsonPath("$.data.STAFF").value(org.hamcrest.Matchers.not(org.hamcrest.Matchers.hasItem("report:export"))));

        Integer stored = jdbc.queryForObject(
                "SELECT COUNT(*) FROM role_permissions WHERE role = 'STAFF' AND permission_code = 'finance:export'",
                Integer.class);
        assertThat(stored).isEqualTo(1);
        mockMvc.perform(get("/api/admin/permissions").header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.effectiveGranted.STAFF")
                        .value(org.hamcrest.Matchers.hasItem("report:export")));
    }

    @Test
    @DisplayName("状态机操作角色对接权限点：当前用户缺少 required_permission 时拒绝流转；SYSTEM 不受限")
    void flowPermissionMapped() throws Exception {
        // 矩阵输出 requiredPermission
        mockMvc.perform(get("/api/admin/flows/matrix").param("module", "VISITOR")
                        .header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].transitions[?(@.action == 'APPROVE')].requiredPermission")
                        .value(org.hamcrest.Matchers.hasItem("visitor:verify")));

        try {
            SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                    new UserPrincipal(12405L, "13900012405", "STAFF", "MANAGER"), null,
                    List.of(new SimpleGrantedAuthority("visitor:register"))));
            assertThatThrownBy(() -> flowEngine.transition("VISITOR", 88001L, "REGISTERED", "APPROVE", null))
                    .isInstanceOf(BizException.class)
                    .satisfies(e -> {
                        assertThat(((BizException) e).getCode()).isEqualTo(2001);
                        assertThat(e.getMessage()).contains("visitor:verify");
                    });

            SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                    new UserPrincipal(12405L, "13900012405", "STAFF", "MANAGER"), null,
                    List.of(new SimpleGrantedAuthority("visitor:verify"))));
            assertThat(flowEngine.transition("VISITOR", 88002L, "REGISTERED", "APPROVE", null))
                    .isEqualTo("APPROVED");
        } finally {
            SecurityContextHolder.clearContext();
        }
        // 系统/内部显式调用不受权限限制
        assertThat(flowEngine.transitionSystem("VISITOR", 88003L, "REGISTERED", "APPROVE", null))
                .isEqualTo("APPROVED");
    }
}

package com.pms.security;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.pms.common.ApiResponse;
import com.pms.dto.response.UserInfoResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 越权场景集成测试：真实加载 Spring 上下文、安全过滤链与 @PreAuthorize。
 *
 * <p>说明：本系统没有"商品/订单"实体（见 docs/01-需求.md Q1），
 * 因此用测试专用 Controller 承载与正式接口相同的权限点，验证的是**安全机制本身**：
 *
 * <table>
 *   <tr><th>原文场景</th><th>本项目等价</th></tr>
 *   <tr><td>POST /api/items</td><td>POST /api/test/items（order:submit）</td></tr>
 *   <tr><td>POST /api/admin/items/1/approve</td><td>POST /api/test/admin/items/1/approve（order:assign）</td></tr>
 *   <tr><td>PUT /api/items/1（他人的）</td><td>PUT /api/test/items/1（OwnershipChecker 校验归属）</td></tr>
 *   <tr><td>PUT /api/admin/users/2/roles</td><td>PUT /api/test/admin/users/2/roles（user:create）</td></tr>
 *   <tr><td>GET 他人订单详情</td><td>GET /api/test/orders/1（order:read + 归属校验）</td></tr>
 * </table>
 *
 * <p>数据库：激活 test Profile，连接 pms_test；每个用例 @Transactional 回滚，不留脏数据。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@Import(PermissionIntegrationTest.TestEndpoints.class)
class PermissionIntegrationTest {

    private static final long STUDENT_A = 101L;
    private static final long STUDENT_B = 102L;
    private static final long ADMIN_ID = 201L;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtTokenProvider tokenProvider;

    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void seedRolePermissions() {
        // 测试库没有种子数据，这里只补本用例用到的权限点映射（事务内回滚）
        insertPermission("RESIDENT", "order:submit");
        insertPermission("RESIDENT", "order:read");
        insertPermission("STAFF", "order:assign");
        insertPermission("STAFF", "order:create_offline");
        insertPermission("ADMIN", "user:create");
    }

    private void insertPermission(String role, String code) {
        jdbc.update("INSERT INTO permissions (code, module, action, description) "
                        + "SELECT ?, SUBSTRING_INDEX(?, ':', 1), SUBSTRING_INDEX(?, ':', -1), ? "
                        + "WHERE NOT EXISTS (SELECT 1 FROM permissions WHERE code = ?)",
                code, code, code, "测试用权限点", code);
        jdbc.update("INSERT IGNORE INTO role_permissions (role, permission_code) VALUES (?, ?)", role, code);
    }

    private String tokenOf(long userId, String userType, String staffRole) {
        return tokenProvider.createToken(
                new UserPrincipal(userId, String.valueOf(2000000 + userId), userType, staffRole));
    }

    // ---------- 1. 未登录 ----------
    @Test
    @DisplayName("1) 未登录调用 POST /api/items → 401 + code 1002")
    void anonymousCannotCreate() throws Exception {
        mockMvc.perform(post("/api/test/items").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(1002));
    }

    // ---------- 2. 学生调用审核接口 ----------
    @Test
    @DisplayName("2) 学生调用 POST /api/admin/items/1/approve → 403 + code 1003")
    void studentCannotApprove() throws Exception {
        mockMvc.perform(post("/api/test/admin/items/1/approve")
                        .header("Authorization", "Bearer " + tokenOf(STUDENT_A, "RESIDENT", null)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));
    }

    // ---------- 3. 学生 A 改学生 B 的东西 ----------
    @Test
    @DisplayName("3) 学生 A 修改学生 B 的商品 → 403 + code 1003")
    void studentCannotModifyOthersItem() throws Exception {
        mockMvc.perform(put("/api/test/items/1")
                        .header("Authorization", "Bearer " + tokenOf(STUDENT_A, "RESIDENT", null))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));
    }

    // ---------- 4. 管理员发布商品 ----------
    @Test
    @DisplayName("4) 物业员工调用 POST /api/items（发布）→ 403 + code 1003")
    void staffCannotCreateResidentItem() throws Exception {
        mockMvc.perform(post("/api/test/items")
                        .header("Authorization", "Bearer " + tokenOf(ADMIN_ID, "STAFF", "MANAGER"))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));
    }

    // ---------- 5. 学生改用户角色 ----------
    @Test
    @DisplayName("5) 学生调用 PUT /api/admin/users/2/roles → 403 + code 1003")
    void studentCannotChangeRoles() throws Exception {
        mockMvc.perform(put("/api/test/admin/users/2/roles")
                        .header("Authorization", "Bearer " + tokenOf(STUDENT_A, "RESIDENT", null))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));
    }

    // ---------- 6. 伪造/无效令牌 ----------
    @Test
    @DisplayName("6) 伪造 JWT → 401 + code 1002")
    void forgedTokenRejected() throws Exception {
        mockMvc.perform(get("/api/test/orders/1").header("Authorization", "Bearer forged.token.value"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(1002));

        // 用另一个密钥签发的令牌（签名不匹配）
        JwtTokenProvider other = new JwtTokenProvider("another-secret-key-32-bytes-long-xxxx", 120);
        String foreign = other.createToken(new UserPrincipal(STUDENT_A, "2000101", "RESIDENT", null));
        mockMvc.perform(get("/api/test/orders/1").header("Authorization", "Bearer " + foreign))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(1002));
    }

    // ---------- 7. 学生 A 查看学生 B 的订单 ----------
    @Test
    @DisplayName("7) 学生 A 查看学生 B 的订单详情 → 403 + code 1003")
    void studentCannotReadOthersOrder() throws Exception {
        mockMvc.perform(get("/api/test/orders/1")
                        .header("Authorization", "Bearer " + tokenOf(STUDENT_A, "RESIDENT", null)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));
    }

    // ---------- 测试专用 Controller ----------
    @TestConfiguration
    static class TestEndpoints {

        @Bean
        TestPermissionController testPermissionController(OwnershipChecker ownershipChecker) {
            return new TestPermissionController(ownershipChecker);
        }
    }

    @RestController
    @RequestMapping("/api/test")
    static class TestPermissionController {

        private final OwnershipChecker ownershipChecker;

        /** 模拟：商品 1 属于学生 B，订单 1 也属于学生 B */
        private static final Long ITEM_OWNER = STUDENT_B;
        private static final Long ORDER_OWNER = STUDENT_B;

        TestPermissionController(OwnershipChecker ownershipChecker) {
            this.ownershipChecker = ownershipChecker;
        }

        @PostMapping("/items")
        @PreAuthorize("hasAuthority('order:submit')")
        public ApiResponse<Map<String, Object>> createItem() {
            return ApiResponse.ok(Map.of("created", true, "by", currentUserId()));
        }

        @PostMapping("/admin/items/{id}/approve")
        @PreAuthorize("hasAuthority('order:assign')")
        public ApiResponse<Map<String, Object>> approve(@PathVariable Long id) {
            return ApiResponse.ok(Map.of("approved", id));
        }

        @PutMapping("/items/{id}")
        @PreAuthorize("hasAuthority('order:submit')")
        public ApiResponse<Map<String, Object>> updateItem(@PathVariable Long id) {
            ownershipChecker.assertOwner(ITEM_OWNER);
            return ApiResponse.ok(Map.of("updated", id));
        }

        @PutMapping("/admin/users/{id}/roles")
        @PreAuthorize("hasAuthority('user:create')")
        public ApiResponse<Map<String, Object>> changeRoles(@PathVariable Long id) {
            return ApiResponse.ok(Map.of("userId", id));
        }

        @GetMapping("/orders/{id}")
        @PreAuthorize("hasAuthority('order:read')")
        public ApiResponse<Map<String, Object>> orderDetail(@PathVariable Long id) {
            ownershipChecker.assertOwner(ORDER_OWNER);
            return ApiResponse.ok(Map.of("orderId", id));
        }

        private Long currentUserId() {
            Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            return auth == null ? null : ((UserPrincipal) auth.getPrincipal()).userId();
        }
    }
}

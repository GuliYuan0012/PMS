package com.pms.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.pms.security.JwtTokenProvider;
import com.pms.security.UserPrincipal;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

/**
 * 工单模块接口测试（对应需求中的"商品模块"）。
 *
 * <p>按 skills/api-testing 规范：正常 / 参数错误 / 未登录 / 无权限 / 状态不允许。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@TestPropertySource(properties = "app.upload-dir=target/test-uploads")
class RepairOrderApiTest {

    private static final long RESIDENT_A = 301L;
    private static final long RESIDENT_B = 302L;
    private static final long STAFF_ID = 401L;

    private static final byte[] PNG_BYTES = {
            (byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0x0D
    };

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtTokenProvider tokenProvider;

    @Autowired
    private JdbcTemplate jdbc;

    private String residentA;
    private String residentB;
    private String staff;

    @BeforeEach
    void setUp() {
        residentA = tokenOf(RESIDENT_A, "RESIDENT", null);
        residentB = tokenOf(RESIDENT_B, "RESIDENT", null);
        staff = tokenOf(STAFF_ID, "STAFF", "MANAGER");
        seedPermissions();
        seedData();
    }

    /** 基础数据：房屋 1 属于 301，房屋 2 属于 302，401 是物业员工。 */
    private void seedData() {
        jdbc.update("INSERT IGNORE INTO house (id, building_no, unit_no, room_no, area, status) "
                + "VALUES (1,'9','1','101',?,'NORMAL')", new java.math.BigDecimal("89.50"));
        jdbc.update("INSERT IGNORE INTO house (id, building_no, unit_no, room_no, area, status) "
                + "VALUES (2,'9','1','102',?,'NORMAL')", new java.math.BigDecimal("89.50"));
        jdbc.update("INSERT IGNORE INTO resident (house_id, user_id, role, status, start_date) "
                + "VALUES (1, 301, 'OWNER', 'ACTIVE', '2025-01-01')");
        jdbc.update("INSERT IGNORE INTO resident (house_id, user_id, role, status, start_date) "
                + "VALUES (2, 302, 'OWNER', 'ACTIVE', '2025-01-01')");
        jdbc.update("INSERT IGNORE INTO sys_user (id, phone, password, real_name, user_type, staff_role, status) "
                + "VALUES (401,'13911110401','x','测试员工','STAFF','WORKER','ACTIVE')");
    }

    private String tokenOf(long id, String type, String staffRole) {
        return "Bearer " + tokenProvider.createToken(
                new UserPrincipal(id, String.valueOf(3000000 + id), type, staffRole));
    }

    private void seedPermissions() {
        insertPerm("RESIDENT", "order:submit");
        insertPerm("RESIDENT", "order:read");
        insertPerm("STAFF", "order:pool");
        insertPerm("STAFF", "order:assign");
        insertPerm("STAFF", "order:invalidate");
    }

    private void insertPerm(String role, String code) {
        jdbc.update("INSERT INTO permissions (code, module, action, description) "
                        + "SELECT ?, SUBSTRING_INDEX(?, ':', 1), SUBSTRING_INDEX(?, ':', -1), ? "
                        + "WHERE NOT EXISTS (SELECT 1 FROM permissions WHERE code = ?)",
                code, code, code, "测试权限", code);
        jdbc.update("INSERT IGNORE INTO role_permissions (role, permission_code) VALUES (?, ?)", role, code);
    }

    private String createBody(long houseId, String category, String desc) {
        return """
                {"houseId":%d,"category":"%s","description":"%s"}
                """.formatted(houseId, category, desc);
    }

    private long createOrder(String token, long houseId, String desc) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/repair-orders")
                        .header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody(houseId, "WATER", desc)))
                .andExpect(status().isOk())
                .andReturn();
        String body = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        return Long.parseLong(body.split("\"id\":")[1].split(",")[0]);
    }

    // ---------- 新建 ----------

    @Test
    @DisplayName("新建工单：正常返回 code=0 且状态为待受理")
    void create_ok() throws Exception {
        mockMvc.perform(post("/api/repair-orders")
                        .header("Authorization", residentA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody(1, "WATER", "厨房水管漏水")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.status").value("PENDING"))
                .andExpect(jsonPath("$.data.creatorId").value(RESIDENT_A));
    }

    @Test
    @DisplayName("新建工单：分类非法返回 40001")
    void create_invalidCategory() throws Exception {
        mockMvc.perform(post("/api/repair-orders")
                        .header("Authorization", residentA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody(1, "FOO", "测试")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
    }

    @Test
    @DisplayName("新建工单：未登录返回 401 + 1002")
    void create_anonymous() throws Exception {
        mockMvc.perform(post("/api/repair-orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody(1, "WATER", "测试")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(1002));
    }

    @Test
    @DisplayName("新建工单：物业员工无 order:submit 权限返回 403 + 1003")
    void create_staffForbidden() throws Exception {
        mockMvc.perform(post("/api/repair-orders")
                        .header("Authorization", staff)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody(1, "WATER", "测试")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));
    }

    // ---------- 列表 / 详情 ----------

    @Test
    @DisplayName("列表：只返回在办状态，已驳回的不出现")
    void list_onlyActive() throws Exception {
        long activeId = createOrder(residentA, 1, "进行中的报修");
        long closedId = createOrder(residentA, 1, "将被驳回的报修");
        mockMvc.perform(post("/api/admin/repair-orders/" + closedId + "/reject")
                        .header("Authorization", staff)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"重复工单\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/repair-orders").header("Authorization", residentA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.list[?(@.id == " + activeId + ")]").exists())
                .andExpect(jsonPath("$.data.list[?(@.id == " + closedId + ")]").doesNotExist());
    }

    @Test
    @DisplayName("列表：分类筛选与关键词搜索生效")
    void list_filterAndSearch() throws Exception {
        createOrder(residentA, 1, "电梯异响需要检查");
        mockMvc.perform(get("/api/repair-orders")
                        .header("Authorization", residentA)
                        .param("category", "WATER"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        mockMvc.perform(get("/api/repair-orders")
                        .header("Authorization", residentA)
                        .param("keyword", "电梯"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.list[0].description").value("电梯异响需要检查"));
    }

    @Test
    @DisplayName("详情：查看他人数据返回 403 + 1003")
    void detail_otherOwnerForbidden() throws Exception {
        long id = createOrder(residentB, 2, "B 的报修");
        mockMvc.perform(get("/api/repair-orders/" + id).header("Authorization", residentA))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));
    }

    // ---------- 审核 ----------

    @Test
    @DisplayName("管理员待审列表：住户调用返回 403 + 1003")
    void adminList_forbiddenForResident() throws Exception {
        mockMvc.perform(get("/api/admin/repair-orders").header("Authorization", residentA))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));
    }

    @Test
    @DisplayName("审核通过：状态变为已派单，并写入流转日志")
    void approve_ok() throws Exception {
        long id = createOrder(residentA, 1, "待审核工单");
        mockMvc.perform(post("/api/admin/repair-orders/" + id + "/approve").header("Authorization", staff))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("ASSIGNED"));

        Integer logs = jdbc.queryForObject(
                "SELECT COUNT(*) FROM repair_order_log WHERE order_id = ? AND action = 'ASSIGN'",
                Integer.class, id);
        org.assertj.core.api.Assertions.assertThat(logs).isEqualTo(1);
    }

    @Test
    @DisplayName("审核通过：对已关闭工单再次审核返回 409 + 2001")
    void approve_illegalTransition() throws Exception {
        long id = createOrder(residentA, 1, "先关闭再审核");
        mockMvc.perform(post("/api/admin/repair-orders/" + id + "/reject")
                        .header("Authorization", staff)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"先关闭\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CLOSED"));

        // CLOSED 是终态，任何流转都应被状态机拒绝
        mockMvc.perform(post("/api/admin/repair-orders/" + id + "/approve").header("Authorization", staff))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(2001));
    }

    @Test
    @DisplayName("审核驳回：不填理由返回 400 + 1001")
    void reject_withoutReason() throws Exception {
        long id = createOrder(residentA, 1, "缺理由的驳回");
        mockMvc.perform(post("/api/admin/repair-orders/" + id + "/reject")
                        .header("Authorization", staff)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"   \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(1001));
    }

    @Test
    @DisplayName("审核驳回：填理由后状态变为已关闭并留痕")
    void reject_ok() throws Exception {
        long id = createOrder(residentA, 1, "应被驳回的工单");
        mockMvc.perform(post("/api/admin/repair-orders/" + id + "/reject")
                        .header("Authorization", staff)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"信息不完整\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CLOSED"));
    }

    // ---------- 上传 ----------

    @Test
    @DisplayName("上传：合规 PNG 返回访问路径")
    void upload_png_ok() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "a.png", "image/png", PNG_BYTES);
        mockMvc.perform(multipart("/api/uploads/image").file(file).header("Authorization", residentA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.url").value(org.hamcrest.Matchers.startsWith("/uploads/repair/")));
    }

    @Test
    @DisplayName("上传：非白名单后缀返回 42201")
    void upload_invalidExt() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "a.gif", "image/gif", PNG_BYTES);
        mockMvc.perform(multipart("/api/uploads/image").file(file).header("Authorization", residentA))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(42201));
    }

    @Test
    @DisplayName("上传：后缀是 png 但内容不是 PNG，返回 42201")
    void upload_fakeContent() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "a.png", "image/png",
                "not-an-image".getBytes(StandardCharsets.UTF_8));
        mockMvc.perform(multipart("/api/uploads/image").file(file).header("Authorization", residentA))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(42201));
    }

    @Test
    @DisplayName("上传：超过 2MB 返回 42201")
    void upload_tooLarge() throws Exception {
        byte[] big = new byte[3 * 1024 * 1024];
        System.arraycopy(PNG_BYTES, 0, big, 0, PNG_BYTES.length);
        MockMultipartFile file = new MockMultipartFile("file", "big.png", "image/png", big);
        mockMvc.perform(multipart("/api/uploads/image").file(file).header("Authorization", residentA))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(42201));
    }

    @Test
    @DisplayName("上传：未登录返回 401 + 1002")
    void upload_anonymous() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "a.png", "image/png", PNG_BYTES);
        mockMvc.perform(multipart("/api/uploads/image").file(file))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(1002));
    }

    @Test
    @DisplayName("修改：非本人返回 403 + 1003")
    void update_otherOwnerForbidden() throws Exception {
        long id = createOrder(residentB, 2, "B 的工单");
        mockMvc.perform(put("/api/repair-orders/" + id)
                        .header("Authorization", residentA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"category":"WATER","description":"改别人的"}
                                """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));
    }

    // ---------- 修复后新增：数据范围与指派校验 ----------

    @Test
    @DisplayName("列表：只返回本人提交的工单，看不到他人的")
    void list_excludesOthersOrders() throws Exception {
        long mine = createOrder(residentA, 1, "我的工单");
        long others = createOrder(residentB, 2, "别人的工单");

        mockMvc.perform(get("/api/repair-orders").header("Authorization", residentA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.list[?(@.id == " + mine + ")]").exists())
                .andExpect(jsonPath("$.data.list[?(@.id == " + others + ")]").doesNotExist());
    }

    @Test
    @DisplayName("新建：为不属于自己的房屋报修返回 403 + 1003")
    void create_houseNotOwned() throws Exception {
        mockMvc.perform(post("/api/repair-orders")
                        .header("Authorization", residentA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody(2, "WATER", "替别人家报修")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));
    }

    @Test
    @DisplayName("审核通过：指派给非物业员工返回 42201")
    void approve_assigneeNotStaff() throws Exception {
        long id = createOrder(residentA, 1, "指派给住户");
        mockMvc.perform(post("/api/admin/repair-orders/" + id + "/approve")
                        .header("Authorization", staff)
                        .param("assigneeId", String.valueOf(RESIDENT_A)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(42201));
    }

    @Test
    @DisplayName("详情：物业员工（有 order:pool）可以查看住户工单")
    void detail_staffCanView() throws Exception {
        long id = createOrder(residentA, 1, "客服要看详情");
        mockMvc.perform(get("/api/repair-orders/" + id).header("Authorization", staff))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(id));
    }

    @Test
    @DisplayName("列表：不支持的排序值返回 42201")
    void list_unsupportedSort() throws Exception {
        mockMvc.perform(get("/api/repair-orders").param("sort", "price").header("Authorization", residentA))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(42201));
    }
}

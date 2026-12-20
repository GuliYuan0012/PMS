package com.pms.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.pms.security.JwtTokenProvider;
import com.pms.security.UserPrincipal;
import com.pms.service.FileService;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

/** 统一附件模块集成：正常、边界（魔数/大小/后缀）、越权、软删与清理幂等（独立 fixture 132xx）。 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@TestPropertySource(properties = "app.upload-dir=target/test-uploads")
class AttachmentSecurityIdempotencyTest {

    private static final long PROJECT = 13201L;
    private static final long HOUSE = 13201L;
    private static final long OWNER = 13211L;
    private static final long OTHER = 13212L;
    private static final long STAFF = 13205L;
    private static final long ADMIN = 13206L;
    private static final long ORDER = 13201L;
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0};

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenProvider tokenProvider;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private FileService fileService;

    private String ownerToken;
    private String otherToken;
    private String staffToken;
    private String adminToken;

    @BeforeEach
    void setUp() {
        jdbc.update("INSERT IGNORE INTO permissions (code, module, action, description) VALUES "
                + "('attachment:read','attachment','read','查看附件'),('attachment:upload','attachment','upload','上传附件'),"
                + "('attachment:manage','attachment','manage','管理附件')");
        jdbc.update("INSERT IGNORE INTO role_permissions (role, permission_code) VALUES "
                + "('RESIDENT','attachment:read'),('RESIDENT','attachment:upload'),"
                + "('STAFF','attachment:read'),('STAFF','attachment:upload'),('STAFF','attachment:manage'),"
                + "('ADMIN','attachment:read'),('ADMIN','attachment:upload'),('ADMIN','attachment:manage')");
        jdbc.update("INSERT IGNORE INTO project (id, name, address, area, building_count, status) VALUES "
                + "(13201,'附件集成小区','附件路',1000,1,'ENABLED')");
        jdbc.update("INSERT IGNORE INTO house (id, project_id, building_no, unit_no, room_no, area, status) "
                + "VALUES (13201,13201,'附1','1','101',90,'OCCUPIED')");
        jdbc.update("INSERT IGNORE INTO sys_user (id, phone, password, real_name, user_type, staff_role, status, created_at) VALUES "
                + "(?, '13900013211', 'x', '附件集成业主', 'RESIDENT', NULL, 'ACTIVE', NOW()), "
                + "(?, '13900013212', 'x', '附件集成他人', 'RESIDENT', NULL, 'ACTIVE', NOW()), "
                + "(?, '13900013205', 'x', '附件集成员工', 'STAFF', 'MANAGER', 'ACTIVE', NOW()), "
                + "(?, '13900013206', 'x', '附件集成超管', 'ADMIN', NULL, 'ACTIVE', NOW())",
                OWNER, OTHER, STAFF, ADMIN);
        jdbc.update("INSERT IGNORE INTO repair_order (id, house_id, creator_id, category, description, urgency, source, status) "
                + "VALUES (13201,13201,13211,'WATER','附件集成测试工单','NORMAL','RESIDENT','PENDING')");

        ownerToken = bearer(OWNER, "RESIDENT", null);
        otherToken = bearer(OTHER, "RESIDENT", null);
        staffToken = bearer(STAFF, "STAFF", "MANAGER");
        adminToken = bearer(ADMIN, "ADMIN", null);
    }

    private String bearer(long id, String role, String staffRole) {
        return "Bearer " + tokenProvider.createToken(new UserPrincipal(id, "1390000" + id, role, staffRole));
    }

    private MockMultipartFile png(String name) {
        return new MockMultipartFile("file", name, "image/png", PNG);
    }

    private long upload(String token, String bizType, long bizId, MockMultipartFile file) throws Exception {
        MvcResult r = mockMvc.perform(multipart("/api/attachments").file(file)
                        .param("bizType", bizType).param("bizId", String.valueOf(bizId))
                        .header("Authorization", token))
                .andExpect(status().isOk())
                .andReturn();
        String body = r.getResponse().getContentAsString();
        return Long.parseLong(body.replaceAll(".*\"id\":(\\d+).*", "$1"));
    }

    @Test
    @DisplayName("正常上传 + 软删 + 重复删除返回 40401（幂等拒绝），列表同步")
    void uploadDeleteIdempotent() throws Exception {
        long id = upload(ownerToken, "REPAIR_ORDER", ORDER, png("a.png"));
        mockMvc.perform(get("/api/attachments").param("bizType", "REPAIR_ORDER")
                        .param("bizId", String.valueOf(ORDER)).header("Authorization", ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].file_name").value("a.png"));

        mockMvc.perform(delete("/api/attachments/" + id).header("Authorization", ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.deleted").value(true));
        mockMvc.perform(get("/api/attachments").param("bizType", "REPAIR_ORDER")
                        .param("bizId", String.valueOf(ORDER)).header("Authorization", ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(0));
        // 重复删除：404 / 40401
        mockMvc.perform(delete("/api/attachments/" + id).header("Authorization", ownerToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40401));
        Integer deleted = jdbc.queryForObject(
                "select cast(is_deleted as signed) from attachment where id = ?", Integer.class, id);
        assertThat(deleted).isEqualTo(1);
    }

    @Test
    @DisplayName("边界校验：魔数不符/后缀不允许/超过 2MB → 42201；空文件 → 1001；未登录 → 1002")
    void uploadBoundaryCodes() throws Exception {
        MockMultipartFile badMagic = new MockMultipartFile("file", "fake.png", "image/png", "not-a-png".getBytes());
        mockMvc.perform(multipart("/api/attachments").file(badMagic)
                        .param("bizType", "REPAIR_ORDER").param("bizId", String.valueOf(ORDER))
                        .header("Authorization", ownerToken))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(42201));

        MockMultipartFile badExt = new MockMultipartFile("file", "a.txt", "text/plain", PNG);
        mockMvc.perform(multipart("/api/attachments").file(badExt)
                        .param("bizType", "REPAIR_ORDER").param("bizId", String.valueOf(ORDER))
                        .header("Authorization", ownerToken))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(42201));

        byte[] big = new byte[2 * 1024 * 1024 + 1];
        System.arraycopy(PNG, 0, big, 0, PNG.length);
        MockMultipartFile tooLarge = new MockMultipartFile("file", "big.png", "image/png", big);
        mockMvc.perform(multipart("/api/attachments").file(tooLarge)
                        .param("bizType", "REPAIR_ORDER").param("bizId", String.valueOf(ORDER))
                        .header("Authorization", ownerToken))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(42201));

        MockMultipartFile empty = new MockMultipartFile("file", "empty.png", "image/png", new byte[0]);
        mockMvc.perform(multipart("/api/attachments").file(empty)
                        .param("bizType", "REPAIR_ORDER").param("bizId", String.valueOf(ORDER))
                        .header("Authorization", ownerToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(1001));

        mockMvc.perform(multipart("/api/attachments").file(png("anon.png"))
                        .param("bizType", "REPAIR_ORDER").param("bizId", String.valueOf(ORDER)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(1002));
    }

    @Test
    @DisplayName("越权：他人业务不可上传 403/1003；住户不能删除员工附件 403/1003；住户不可清理 403/1003")
    void forbiddenOperations() throws Exception {
        mockMvc.perform(multipart("/api/attachments").file(png("other.png"))
                        .param("bizType", "REPAIR_ORDER").param("bizId", String.valueOf(ORDER))
                        .header("Authorization", otherToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));

        // 员工为工单上传附件（不受住户归属限制）
        long staffAttachment = upload(staffToken, "REPAIR_ORDER", ORDER, png("staff.png"));
        // 住户删除员工上传的附件：非上传人且无 attachment:manage → 403/1003
        mockMvc.perform(delete("/api/attachments/" + staffAttachment).header("Authorization", ownerToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));

        mockMvc.perform(post("/api/admin/attachments/cleanup").header("Authorization", ownerToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));
    }

    @Test
    @DisplayName("清理幂等：被引用附件保留，清理第二次无文件/记录可清")
    void cleanupIdempotent() throws Exception {
        long kept = upload(ownerToken, "REPAIR_ORDER", ORDER, png("keep.png"));
        String url = jdbc.queryForObject("select file_path from attachment where id = ?", String.class, kept);
        Path physical = fileService.root().resolve(url.substring("/uploads/".length()));
        assertThat(Files.exists(physical)).isTrue();

        mockMvc.perform(post("/api/admin/attachments/cleanup").header("Authorization", staffToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
        mockMvc.perform(post("/api/admin/attachments/cleanup").header("Authorization", staffToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.filesDeleted").value(0))
                .andExpect(jsonPath("$.data.filesPurged").value(0))
                .andExpect(jsonPath("$.data.rowsPurged").value(0));

        assertThat(Files.exists(physical)).isTrue();
        mockMvc.perform(get("/api/attachments").param("bizType", "REPAIR_ORDER")
                        .param("bizId", String.valueOf(ORDER)).header("Authorization", ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1));
    }
}

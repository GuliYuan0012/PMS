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
import com.pms.service.FileStorageService;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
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

/** 统一附件：上传（魔数/大小/随机路径）、按业务查询、软删与业务引用校验、孤儿清理任务、权限。 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@TestPropertySource(properties = "app.upload-dir=target/test-uploads")
class AttachmentApiTest {

    private static final long PROJECT = 11801L;
    private static final long HOUSE = 11801L;
    private static final long OWNER = 11811L;
    private static final long OTHER = 11812L;
    private static final long STAFF = 11805L;
    private static final long ADMIN = 11806L;
    private static final long ORDER = 11801L;
    private static final long NOTICE = 11801L;
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0};

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenProvider tokenProvider;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private FileStorageService storageService;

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
                + "(11801,'附件测试小区','附件路',1000,1,'ENABLED')");
        jdbc.update("INSERT IGNORE INTO house (id, project_id, building_no, unit_no, room_no, area, status) "
                + "VALUES (11801, 11801, '附栋', '1', '101', 90, 'OCCUPIED')");
        jdbc.update("INSERT IGNORE INTO sys_user (id, phone, password, real_name, user_type, staff_role, status, created_at) VALUES "
                + "(?, '13900011811', 'x', '附件测试业主', 'RESIDENT', NULL, 'ACTIVE', NOW()), "
                + "(?, '13900011812', 'x', '附件测试他人', 'RESIDENT', NULL, 'ACTIVE', NOW()), "
                + "(?, '13900011805', 'x', '附件测试员工', 'STAFF', 'MANAGER', 'ACTIVE', NOW()), "
                + "(?, '13900011806', 'x', '附件测试超管', 'ADMIN', NULL, 'ACTIVE', NOW())",
                OWNER, OTHER, STAFF, ADMIN);
        jdbc.update("INSERT IGNORE INTO resident (id, house_id, user_id, role, status, start_date) "
                + "VALUES (11851, 11801, 11811, 'TENANT', 'ACTIVE', '2025-01-01')");
        jdbc.update("INSERT IGNORE INTO repair_order (id, house_id, creator_id, category, description, urgency, source, status) "
                + "VALUES (11801, 11801, 11811, 'WATER', '附件测试工单', 'NORMAL', 'RESIDENT', 'PENDING'), "
                + "(11802, 11801, 11811, 'WATER', '待删工单', 'NORMAL', 'RESIDENT', 'PENDING')");
        jdbc.update("INSERT IGNORE INTO notice (id, title, content, scope_type, publisher_id, published_at, status) "
                + "VALUES (11801, '附件测试公告', '内容', 'ALL', 11805, NOW(), 'PUBLISHED')");
        jdbc.update("INSERT IGNORE INTO lease_contract (id, project_id, house_id, lessor_name, lessee_resident_id, "
                + "start_date, end_date, rent_fen, deposit_fen, pay_cycle, status) "
                + "VALUES (11801, 11801, 11801, '业主甲', 11851, '2025-01-01', '2027-01-01', 300000, 0, 'MONTHLY', 'ACTIVE')");

        ownerToken = bearer(OWNER, "RESIDENT", null);
        otherToken = bearer(OTHER, "RESIDENT", null);
        staffToken = bearer(STAFF, "STAFF", "MANAGER");
        adminToken = bearer(ADMIN, "ADMIN", null);
    }

    private String bearer(long id, String role, String staffRole) {
        return "Bearer " + tokenProvider.createToken(new UserPrincipal(id, "1390000" + id, role, staffRole));
    }

    private MockMultipartFile pngFile(String name) {
        return new MockMultipartFile("file", name, "image/png", PNG);
    }

    private long upload(String token, MockMultipartFile file, String bizType, long bizId) throws Exception {
        MvcResult r = mockMvc.perform(multipart("/api/attachments").file(file)
                        .param("bizType", bizType).param("bizId", String.valueOf(bizId))
                        .header("Authorization", token))
                .andExpect(status().isOk())
                .andReturn();
        return Long.parseLong(r.getResponse().getContentAsString().replaceAll(".*\"id\":(\\d+).*", "$1"));
    }

    private Path fileOf(String url) {
        String rel = url.startsWith("/uploads/") ? url.substring("/uploads/".length()) : url;
        return storageService.root().resolve(rel).normalize();
    }

    @Test
    @DisplayName("上传 + 按业务查询 + 随机路径落盘；魔数不符/超大小被拒")
    void uploadListAndStorage() throws Exception {
        MvcResult r = mockMvc.perform(multipart("/api/attachments").file(pngFile("photo.png"))
                        .param("bizType", "REPAIR_ORDER").param("bizId", String.valueOf(ORDER))
                        .header("Authorization", ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.biz_type").value("REPAIR_ORDER"))
                .andExpect(jsonPath("$.data.biz_id").value((int) ORDER))
                .andExpect(jsonPath("$.data.file_name").value("photo.png"))
                .andExpect(jsonPath("$.data.content_type").value("image/png"))
                .andExpect(jsonPath("$.data.size_bytes").value(PNG.length))
                .andExpect(jsonPath("$.data.uploader_id").value((int) OWNER))
                .andExpect(jsonPath("$.data.file_path").value(org.hamcrest.Matchers.startsWith("/uploads/repair/")))
                .andReturn();
        String body = r.getResponse().getContentAsString();
        long id = Long.parseLong(body.replaceAll(".*\"id\":(\\d+).*", "$1"));
        String url = body.replaceAll(".*\"file_path\":\"([^\"]+)\".*", "$1");
        Path path = fileOf(url);
        assertThat(Files.exists(path)).isTrue();
        // 路径不可预测：不含原始文件名；两次上传目录/文件名都不同
        assertThat(url).doesNotContain("photo");
        String url2 = mockMvc.perform(multipart("/api/attachments").file(pngFile("photo.png"))
                        .param("bizType", "REPAIR_ORDER").param("bizId", String.valueOf(ORDER))
                        .header("Authorization", ownerToken))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String urlB = url2.replaceAll(".*\"file_path\":\"([^\"]+)\".*", "$1");
        assertThat(urlB).isNotEqualTo(url);

        mockMvc.perform(get("/api/attachments").param("bizType", "REPAIR_ORDER")
                        .param("bizId", String.valueOf(ORDER)).header("Authorization", ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2))
                .andExpect(jsonPath("$.data[?(@.id == " + id + ")].file_name").value(org.hamcrest.Matchers.hasItem("photo.png")));

        // 魔数不符
        MockMultipartFile bad = new MockMultipartFile("file", "fake.png", "image/png", "not-a-png".getBytes());
        mockMvc.perform(multipart("/api/attachments").file(bad)
                        .param("bizType", "REPAIR_ORDER").param("bizId", String.valueOf(ORDER))
                        .header("Authorization", ownerToken))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(42201));

        // 超过 2MB 配置上限
        byte[] big = new byte[2 * 1024 * 1024 + 1];
        System.arraycopy(PNG, 0, big, 0, PNG.length);
        MockMultipartFile bigFile = new MockMultipartFile("file", "big.png", "image/png", big);
        mockMvc.perform(multipart("/api/attachments").file(bigFile)
                        .param("bizType", "REPAIR_ORDER").param("bizId", String.valueOf(ORDER))
                        .header("Authorization", ownerToken))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    @DisplayName("权限与业务归属：他人业务不可上传/查询；住户不能给公告传附件；员工/超管可；上传人可删")
    void accessControl() throws Exception {
        // 他人无法给别人的工单上传/查询
        mockMvc.perform(multipart("/api/attachments").file(pngFile("a.png"))
                        .param("bizType", "REPAIR_ORDER").param("bizId", String.valueOf(ORDER))
                        .header("Authorization", otherToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));
        mockMvc.perform(get("/api/attachments").param("bizType", "REPAIR_ORDER")
                        .param("bizId", String.valueOf(ORDER)).header("Authorization", otherToken))
                .andExpect(status().isForbidden());

        // 住户不能给公告传附件（公告维护属员工）
        mockMvc.perform(multipart("/api/attachments").file(pngFile("n.png"))
                        .param("bizType", "NOTICE").param("bizId", String.valueOf(NOTICE))
                        .header("Authorization", ownerToken))
                .andExpect(status().isForbidden());

        // 员工可给公告上传；住户上传的工单附件员工可删（attachment:manage）
        long noticeAtt = upload(staffToken, pngFile("notice.png"), "NOTICE", NOTICE);
        long orderAtt = upload(ownerToken, pngFile("order.png"), "REPAIR_ORDER", ORDER);
        mockMvc.perform(delete("/api/attachments/" + noticeAtt).header("Authorization", ownerToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/attachments/" + orderAtt).header("Authorization", staffToken))
                .andExpect(status().isOk());
        // 非法业务类型
        mockMvc.perform(multipart("/api/attachments").file(pngFile("x.png"))
                        .param("bizType", "BAD_TYPE").param("bizId", "1")
                        .header("Authorization", staffToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
        // 业务不存在
        mockMvc.perform(multipart("/api/attachments").file(pngFile("x.png"))
                        .param("bizType", "REPAIR_ORDER").param("bizId", "999999")
                        .header("Authorization", staffToken))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("软删除：列表不再返回、写删审计、重复删除 404；关联业务不存在时拒绝删除（42201）")
    void deleteSoftAndBizReference() throws Exception {
        long id = upload(ownerToken, pngFile("del.png"), "REPAIR_ORDER", ORDER);
        mockMvc.perform(delete("/api/attachments/" + id).header("Authorization", ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.deleted").value(true));

        mockMvc.perform(get("/api/attachments").param("bizType", "REPAIR_ORDER")
                        .param("bizId", String.valueOf(ORDER)).header("Authorization", ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(0));
        java.util.Map<String, Object> row = jdbc.queryForMap(
                "select cast(is_deleted as signed) as is_deleted, deleted_at, deleted_by from attachment where id = ?", id);
        assertThat(((Number) row.get("is_deleted")).intValue()).isEqualTo(1);
        assertThat(row.get("deleted_at")).isNotNull();
        assertThat(((Number) row.get("deleted_by")).longValue()).isEqualTo(OWNER);
        Integer audits = jdbc.queryForObject(
                "select count(*) from audit_logs where action = 'ATTACHMENT_DELETE' and target = ?",
                Integer.class, "attachment:" + id);
        assertThat(audits).isEqualTo(1);

        mockMvc.perform(delete("/api/attachments/" + id).header("Authorization", ownerToken))
                .andExpect(status().isNotFound());

        // 关联业务被删后，附件删除校验失败（42201）
        long id2 = upload(ownerToken, pngFile("orphan-ref.png"), "REPAIR_ORDER", 11802);
        jdbc.update("delete from repair_order where id = 11802");
        mockMvc.perform(delete("/api/attachments/" + id2).header("Authorization", staffToken))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(42201));
        Integer still = jdbc.queryForObject(
                "select cast(is_deleted as signed) from attachment where id = ?", Integer.class, id2);
        assertThat(still).isZero();
    }

    @Test
    @DisplayName("孤儿文件清理：无引用且过期文件删除；新文件/被引用文件保留；超期软删记录彻底清理")
    void cleanupOrphans() throws Exception {
        // 被附件引用的文件
        long keepId = upload(ownerToken, pngFile("keep.png"), "REPAIR_ORDER", ORDER);
        String keepUrl = jdbc.queryForObject("select file_path from attachment where id = ?", String.class, keepId);
        Path keepPath = fileOf(keepUrl);
        assertThat(Files.exists(keepPath)).isTrue();

        // 被业务表 URL 字段引用的历史上传文件（lease_contract.attachment_urls）
        Path leaseRef = storageService.root().resolve("repair/lease-ref-" + System.nanoTime() + ".png");
        Files.createDirectories(leaseRef.getParent());
        Files.write(leaseRef, PNG);
        String leaseUrl = "/uploads/" + storageService.root().relativize(leaseRef).toString().replace("\\", "/");
        jdbc.update("update lease_contract set attachment_urls = ? where id = 11801", leaseUrl);

        // 旧孤儿文件（3 天前，无引用）
        Path oldOrphan = storageService.root().resolve("repair/old-orphan-" + System.nanoTime() + ".png");
        Files.write(oldOrphan, PNG);
        Files.setLastModifiedTime(oldOrphan, FileTime.from(Instant.now().minus(3, ChronoUnit.DAYS)));

        // 新孤儿文件（刚刚，无引用）→ 未到保留时长，保留
        Path newOrphan = storageService.root().resolve("repair/new-orphan-" + System.nanoTime() + ".png");
        Files.write(newOrphan, PNG);

        // 超期软删记录 + 其物理文件（10 天前删除）
        Path softDeletedFile = storageService.root().resolve("repair/softdel-" + System.nanoTime() + ".png");
        Files.write(softDeletedFile, PNG);
        String softUrl = "/uploads/" + storageService.root().relativize(softDeletedFile).toString().replace("\\", "/");
        jdbc.update("insert into attachment (biz_type, biz_id, file_name, file_path, content_type, size_bytes, uploader_id, "
                + "is_deleted, deleted_at, deleted_by) values ('REPAIR_ORDER', 11801, 'old.png', ?, 'image/png', ?, ?, 1, "
                + "date_sub(now(), interval 10 day), ?)", softUrl, PNG.length, OWNER, OWNER);

        mockMvc.perform(post("/api/admin/attachments/cleanup").header("Authorization", staffToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.filesDeleted").value(org.hamcrest.Matchers.greaterThanOrEqualTo(1)))
                .andExpect(jsonPath("$.data.rowsPurged").value(org.hamcrest.Matchers.greaterThanOrEqualTo(1)));
        assertThat(Files.exists(keepPath)).isTrue();
        assertThat(Files.exists(leaseRef)).isTrue();
        assertThat(Files.exists(newOrphan)).isTrue();
        assertThat(Files.exists(oldOrphan)).isFalse();
        assertThat(Files.exists(softDeletedFile)).isFalse();

        Integer softRows = jdbc.queryForObject(
                "select count(*) from attachment where file_path = ?", Integer.class, softUrl);
        assertThat(softRows).isZero();
        Integer audits = jdbc.queryForObject(
                "select count(*) from audit_logs where action = 'ATTACHMENT_CLEANUP'", Integer.class);
        assertThat(audits).isGreaterThanOrEqualTo(1);

        // 住户不可触发清理
        mockMvc.perform(post("/api/admin/attachments/cleanup").header("Authorization", ownerToken))
                .andExpect(status().isForbidden());
    }
}

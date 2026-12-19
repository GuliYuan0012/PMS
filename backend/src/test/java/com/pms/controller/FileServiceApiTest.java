package com.pms.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.pms.security.JwtTokenProvider;
import com.pms.security.UserPrincipal;
import com.pms.job.ScheduledJobRegistry;
import com.pms.service.AttachmentService;
import com.pms.service.FileService;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

/** FileService 统一入口：按 businessType 分目录、旧上传兼容转发（@Deprecated）、模块登记附件、唯一调度。 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@TestPropertySource(properties = "app.upload-dir=target/test-uploads")
class FileServiceApiTest {

    private static final long PROJECT = 11901L;
    private static final long HOUSE = 11901L;
    private static final long OWNER = 11911L;
    private static final long STAFF = 11915L;
    private static final long ADMIN = 11916L;
    private static final long RESIDENT = 11951L;
    private static final long LEASE = 11901L;
    private static final long NOTICE = 11901L;
    private static final long ORDER = 11901L;
    private static final long KEY = 11901L;
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0};

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenProvider tokenProvider;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private FileService fileService;
    @Autowired private ScheduledJobRegistry jobRegistry;

    private String ownerToken;
    private String staffToken;
    private String adminToken;

    @BeforeEach
    void setUp() {
        jdbc.update("INSERT IGNORE INTO permissions (code, module, action, description) VALUES "
                + "('attachment:read','attachment','read','查看附件'),('attachment:upload','attachment','upload','上传附件'),"
                + "('attachment:manage','attachment','manage','管理附件'),"
                + "('lease:read','lease','read','查看合同'),('lease:manage','lease','manage','管理合同')");
        jdbc.update("INSERT IGNORE INTO role_permissions (role, permission_code) VALUES "
                + "('RESIDENT','attachment:read'),('RESIDENT','attachment:upload'),"
                + "('STAFF','attachment:read'),('STAFF','attachment:upload'),('STAFF','attachment:manage'),"
                + "('ADMIN','attachment:read'),('ADMIN','attachment:upload'),('ADMIN','attachment:manage'),"
                + "('ADMIN','lease:read'),('ADMIN','lease:manage')");
        jdbc.update("INSERT IGNORE INTO project (id, name, address, area, building_count, status) VALUES "
                + "(11901,'文件测试小区','文件路',1000,1,'ENABLED')");
        jdbc.update("INSERT IGNORE INTO house (id, project_id, building_no, unit_no, room_no, area, status) "
                + "VALUES (11901, 11901, '文栋', '1', '101', 90, 'OCCUPIED')");
        jdbc.update("INSERT IGNORE INTO sys_user (id, phone, password, real_name, user_type, staff_role, status, created_at) VALUES "
                + "(?, '13900011911', 'x', '文件测试业主', 'RESIDENT', NULL, 'ACTIVE', NOW()), "
                + "(?, '13900011915', 'x', '文件测试员工', 'STAFF', 'MANAGER', 'ACTIVE', NOW()), "
                + "(?, '13900011916', 'x', '文件测试超管', 'ADMIN', NULL, 'ACTIVE', NOW())", OWNER, STAFF, ADMIN);
        jdbc.update("INSERT IGNORE INTO resident (id, house_id, user_id, role, status, start_date) "
                + "VALUES (11951, 11901, 11911, 'TENANT', 'ACTIVE', '2025-01-01')");
        jdbc.update("INSERT IGNORE INTO repair_order (id, house_id, creator_id, category, description, urgency, source, status) "
                + "VALUES (11901, 11901, 11911, 'WATER', '文件测试工单', 'NORMAL', 'RESIDENT', 'PENDING')");
        jdbc.update("INSERT IGNORE INTO notice (id, title, content, scope_type, publisher_id, published_at, status) "
                + "VALUES (11901, '文件测试公告', '内容', 'ALL', 11915, NOW(), 'PUBLISHED')");
        jdbc.update("INSERT IGNORE INTO key_record (id, project_id, house_id, key_type, quantity, available_quantity, status) "
                + "VALUES (11901, 11901, 11901, 'DOOR', 1, 1, 'IN_STOCK')");
        jdbc.update("INSERT IGNORE INTO lease_contract (id, project_id, house_id, lessor_name, lessee_resident_id, "
                + "start_date, end_date, rent_fen, deposit_fen, pay_cycle, status) "
                + "VALUES (11901, 11901, 11901, '业主甲', 11951, '2025-01-01', '2027-01-01', 300000, 0, 'MONTHLY', 'ACTIVE')");

        ownerToken = bearer(OWNER, "RESIDENT", null);
        staffToken = bearer(STAFF, "STAFF", "MANAGER");
        adminToken = bearer(ADMIN, "ADMIN", null);
    }

    private String bearer(long id, String role, String staffRole) {
        return "Bearer " + tokenProvider.createToken(new UserPrincipal(id, "1390000" + id, role, staffRole));
    }

    private MockMultipartFile pngFile(String name) {
        return new MockMultipartFile("file", name, "image/png", PNG);
    }

    @Test
    @DisplayName("按 businessType 分目录：公告→notice、租赁→lease、钥匙→key；文件实际落盘且不可预测")
    void businessTypeDirectories() throws Exception {
        MvcResult r = mockMvc.perform(multipart("/api/attachments").file(pngFile("notice.png"))
                        .param("bizType", "NOTICE").param("bizId", String.valueOf(NOTICE))
                        .header("Authorization", staffToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.file_path").value(org.hamcrest.Matchers.startsWith("/uploads/notice/")))
                .andReturn();
        String url = r.getResponse().getContentAsString().replaceAll(".*\"file_path\":\"([^\"]+)\".*", "$1");
        assertThat(url).doesNotContain("notice.png");
        Path p = fileService.root().resolve(url.substring("/uploads/".length()));
        assertThat(Files.exists(p)).isTrue();

        // 租赁：住户本人可为自己的合同上传
        mockMvc.perform(multipart("/api/attachments").file(pngFile("lease.png"))
                        .param("bizType", "LEASE").param("bizId", String.valueOf(LEASE))
                        .header("Authorization", ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.file_path").value(org.hamcrest.Matchers.startsWith("/uploads/lease/")));

        // 钥匙：新增业务类型（V35 CHECK 已允许）
        mockMvc.perform(multipart("/api/attachments").file(pngFile("key.png"))
                        .param("bizType", "KEY").param("bizId", String.valueOf(KEY))
                        .header("Authorization", staffToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.file_path").value(org.hamcrest.Matchers.startsWith("/uploads/key/")));
    }

    @Test
    @DisplayName("旧接口 /api/uploads/image 保留并转发：无业务ID→旧目录 repair；带 businessType+businessId→走统一上传写附件表；校验同一份")
    void legacyEndpointForwarding() throws Exception {
        // 无业务ID：旧行为，仅落盘（默认 repair 目录）
        mockMvc.perform(multipart("/api/uploads/image").file(pngFile("legacy.png"))
                        .header("Authorization", ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.url").value(org.hamcrest.Matchers.startsWith("/uploads/repair/")))
                .andExpect(jsonPath("$.data.fileName").value(org.hamcrest.Matchers.endsWith(".png")));

        // 带 businessType 但无 businessId：按业务类型分目录，仍只落盘
        mockMvc.perform(multipart("/api/uploads/image").file(pngFile("insp.png"))
                        .param("businessType", "INSPECTION")
                        .header("Authorization", staffToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.url").value(org.hamcrest.Matchers.startsWith("/uploads/inspection/")));

        // 带 businessType + businessId：转发到统一上传（写 attachment 表 + 审计）
        MvcResult r = mockMvc.perform(multipart("/api/uploads/image").file(pngFile("leaselegacy.png"))
                        .param("businessType", "LEASE").param("businessId", String.valueOf(LEASE))
                        .header("Authorization", staffToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.url").value(org.hamcrest.Matchers.startsWith("/uploads/lease/")))
                .andExpect(jsonPath("$.data.fileName").value("leaselegacy.png"))
                .andReturn();
        String url = r.getResponse().getContentAsString().replaceAll(".*\"url\":\"([^\"]+)\".*", "$1");
        Integer rows = jdbc.queryForObject(
                "select count(*) from attachment where biz_type = 'LEASE' and biz_id = ? and file_path = ? and is_deleted = 0",
                Integer.class, LEASE, url);
        assertThat(rows).isEqualTo(1);

        // 统一校验：旧接口同样拒绝魔数不符
        MockMultipartFile bad = new MockMultipartFile("file", "fake.png", "image/png", "not-a-png".getBytes());
        mockMvc.perform(multipart("/api/uploads/image").file(bad).header("Authorization", ownerToken))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(42201));
        // 未登录仍 401
        mockMvc.perform(multipart("/api/uploads/image").file(pngFile("anon.png")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(1002));
    }

    @Test
    @DisplayName("模块替换：租赁创建时把 attachment_urls 登记到 attachment 表，可按业务查询到")
    void leaseRegistersAttachments() throws Exception {
        MvcResult r = mockMvc.perform(post("/api/admin/lease/contracts").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"lessorName\":\"业主甲\",\"houseId\":11901,\"lesseeResidentId\":11951,"
                                + "\"startDate\":\"2027-02-01\",\"endDate\":\"2027-12-31\",\"rentFen\":300000,"
                                + "\"depositFen\":500000,\"payCycle\":\"MONTHLY\","
                                + "\"attachments\":[\"/uploads/lease/a.jpg\",\"/uploads/lease/b.png\"]}"))
                .andExpect(status().isOk())
                .andReturn();
        long leaseId = Long.parseLong(r.getResponse().getContentAsString().replaceAll(".*\"id\":(\\d+).*", "$1"));
        mockMvc.perform(get("/api/attachments").param("bizType", "LEASE").param("bizId", String.valueOf(leaseId))
                        .header("Authorization", staffToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2))
                .andExpect(jsonPath("$.data[0].file_name").value("a.jpg"))
                .andExpect(jsonPath("$.data[0].file_path").value("/uploads/lease/a.jpg"));
        Integer rows = jdbc.queryForObject(
                "select count(*) from attachment where biz_type = 'LEASE' and biz_id = ? and is_deleted = 0",
                Integer.class, leaseId);
        assertThat(rows).isEqualTo(2);
    }

    @Test
    @DisplayName("唯一调度：服务层不再自建 @Scheduled，清理任务注册在 sched_job 注册表（attachment-cleanup）")
    void singleScheduledCleanup() throws Exception {
        long fileScheduled = java.util.Arrays.stream(FileService.class.getDeclaredMethods())
                .filter(m -> m.isAnnotationPresent(Scheduled.class)).count();
        long attachmentScheduled = java.util.Arrays.stream(AttachmentService.class.getDeclaredMethods())
                .filter(m -> m.isAnnotationPresent(Scheduled.class)).count();
        assertThat(fileScheduled).isZero();
        assertThat(attachmentScheduled).isZero();
        assertThat(jobRegistry.handler("attachment-cleanup")).isNotNull();
        assertThat(jdbc.queryForObject("select count(*) from sched_job where job_name = 'attachment-cleanup'",
                Integer.class)).isEqualTo(1);

        mockMvc.perform(post("/api/admin/attachments/cleanup").header("Authorization", staffToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.scannedFiles").exists());
    }
}

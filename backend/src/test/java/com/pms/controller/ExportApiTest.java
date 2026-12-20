package com.pms.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.pms.security.JwtTokenProvider;
import com.pms.security.UserPrincipal;
import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.List;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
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
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

/** 五类列表 Excel 导出：权限、文件头、内容、审计、数据范围。 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@TestPropertySource(properties = "app.upload-dir=target/test-uploads")
class ExportApiTest {

    private static final long PROJECT = 11301L;
    private static final long HOUSE = 11301L;
    private static final long OWNER = 11311L;
    private static final long ADMIN = 11306L;
    private static final long BILL = 11301L;
    private static final long PAYMENT = 11301L;
    private static final long ORDER = 11301L;

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenProvider tokenProvider;
    @Autowired private JdbcTemplate jdbc;

    private String adminToken;
    private String residentToken;

    @BeforeEach
    void setUp() {
        jdbc.update("INSERT IGNORE INTO permissions (code, module, action, description) VALUES "
                + "('bill:read_all','bill','read_all','查看全部账单'),('order:pool','order','pool','工单池'),"
                + "('user:read','user','read','查看用户'),('system:audit','system','audit','查看审计日志')");
        jdbc.update("INSERT IGNORE INTO role_permissions (role, permission_code) VALUES "
                + "('ADMIN','bill:read_all'),('ADMIN','order:pool'),('ADMIN','user:read'),('ADMIN','system:audit')");
        jdbc.update("INSERT IGNORE INTO fee_item (id, name, charge_type, unit_price_fen, enabled) VALUES (1, '物业费', 'AREA', 250, 1)");
        jdbc.update("INSERT IGNORE INTO project (id, name, address, area, building_count, status) VALUES "
                + "(11301,'导出测试小区','导出路',1000,1,'ENABLED')");
        jdbc.update("INSERT IGNORE INTO house (id, project_id, building_no, unit_no, room_no, area, status) "
                + "VALUES (11301, 11301, '导栋', '1', '101', 100, 'OCCUPIED')");
        jdbc.update("INSERT IGNORE INTO sys_user (id, phone, password, real_name, user_type, status, created_at) VALUES "
                + "(11311, '13900011311', 'x', '导出测试业主', 'RESIDENT', 'ACTIVE', NOW()), "
                + "(11306, '13900011306', 'x', '导出测试超管', 'ADMIN', 'ACTIVE', NOW())");
        jdbc.update("INSERT IGNORE INTO bill (id, house_id, fee_item_id, `period`, amount_fen, paid_fen, snapshot_area, "
                + "snapshot_price_fen, due_date, status) VALUES "
                + "(11301, 11301, 1, '2041-01', 12345, 0, 100, 250, '2041-01-31', 'PENDING')");
        jdbc.update("INSERT IGNORE INTO payment (id, bill_id, payer_id, channel, trade_no, amount_fen, status, paid_at, remark) "
                + "VALUES (11301, 11301, 11311, 'WECHAT', 'EXP-T-11301', 12345, 'SUCCESS', NOW(), '导出测试缴费')");
        jdbc.update("INSERT IGNORE INTO repair_order (id, house_id, creator_id, category, description, urgency, source, status) "
                + "VALUES (11301, 11301, 11311, 'WATER', '导出测试报修', 'NORMAL', 'RESIDENT', 'PENDING')");

        adminToken = "Bearer " + tokenProvider.createToken(new UserPrincipal(ADMIN, "13900011306", "ADMIN", null));
        residentToken = "Bearer " + tokenProvider.createToken(new UserPrincipal(OWNER, "13900011311", "RESIDENT", null));
    }

    private List<List<String>> readWorkbook(byte[] bytes) throws Exception {
        List<List<String>> rows = new ArrayList<>();
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            Sheet sheet = wb.getSheetAt(0);
            for (int i = 0; i <= sheet.getLastRowNum(); i++) {
                Row row = sheet.getRow(i);
                List<String> cells = new ArrayList<>();
                if (row != null) {
                    for (int c = 0; c < row.getLastCellNum(); c++) {
                        cells.add(row.getCell(c) == null ? "" : row.getCell(c).getStringCellValue());
                    }
                }
                rows.add(cells);
            }
        }
        return rows;
    }

    @Test
    @DisplayName("账单明细导出：xlsx + 时间戳文件名 + 数据行 + 写 EXPORT_BILLS 审计")
    void billExport() throws Exception {
        MvcResult r = mockMvc.perform(get("/api/admin/bills/export").param("period", "2041-01")
                        .header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(r.getResponse().getContentType()).contains("spreadsheetml.sheet");
        assertThat(r.getResponse().getHeader("Content-Disposition"))
                .matches("attachment; filename=\"bills_\\d{8}_\\d{6}\\.xlsx\"");

        List<List<String>> rows = readWorkbook(r.getResponse().getContentAsByteArray());
        assertThat(rows.get(0)).contains("账单ID", "房屋", "费用项", "账期", "应收(元)", "已缴(元)", "状态");
        boolean found = rows.stream().anyMatch(row -> row.size() >= 8
                && "11301".equals(row.get(0)) && "123.45".equals(row.get(4)) && "PENDING".equals(row.get(7)));
        assertThat(found).isTrue();

        Integer audits = jdbc.queryForObject(
                "select count(*) from audit_logs where action = 'EXPORT_BILLS' and actor_id = ?", Integer.class, ADMIN);
        assertThat(audits).isEqualTo(1);
        String detail = jdbc.queryForObject(
                "select detail_json from audit_logs where action = 'EXPORT_BILLS' order by id desc limit 1", String.class);
        assertThat(detail).contains("period=2041-01").contains("success: true");
    }

    @Test
    @DisplayName("缴费流水 / 工单列表 / 业主列表导出内容正确")
    void otherExports() throws Exception {
        byte[] payBytes = mockMvc.perform(get("/api/admin/payments/export").param("status", "SUCCESS")
                        .header("Authorization", adminToken))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        List<List<String>> payRows = readWorkbook(payBytes);
        assertThat(payRows.get(0)).contains("缴费ID", "交易号", "金额(元)", "付款人");
        assertThat(payRows.stream().anyMatch(row -> row.size() >= 9
                && "11301".equals(row.get(0)) && "EXP-T-11301".equals(row.get(6))
                && "123.45".equals(row.get(7)) && "139****1311".equals(row.get(4)))).isTrue();
        assertThat(payRows.stream().noneMatch(row -> row.contains("13900011311"))).isTrue();

        byte[] orderBytes = mockMvc.perform(get("/api/admin/repair-orders/export")
                        .header("Authorization", adminToken))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        List<List<String>> orderRows = readWorkbook(orderBytes);
        assertThat(orderRows.get(0)).contains("工单ID", "问题描述", "报修人");
        assertThat(orderRows.stream().anyMatch(row -> row.contains("导出测试报修"))).isTrue();

        // 默认只导出业主（RESIDENT）
        byte[] userBytes = mockMvc.perform(get("/api/admin/users/export").header("Authorization", adminToken))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        List<List<String>> userRows = readWorkbook(userBytes);
        assertThat(userRows.get(0)).contains("用户ID", "手机号", "姓名", "用户类型");
        assertThat(userRows.stream().anyMatch(row -> row.size() >= 2
                && "139****1311".equals(row.get(1)) && "RESIDENT".equals(row.get(3)))).isTrue();
        assertThat(userRows.stream().noneMatch(row -> row.contains("13900011311"))).isTrue();
        assertThat(userRows.stream().noneMatch(row -> row.contains("13900011306"))).isTrue();

        Integer audits = jdbc.queryForObject(
                "select count(*) from audit_logs where action in ('EXPORT_PAYMENTS','EXPORT_ORDERS','EXPORT_OWNERS') "
                        + "and actor_id = ?", Integer.class, ADMIN);
        assertThat(audits).isGreaterThanOrEqualTo(3);
    }

    @Test
    @DisplayName("审计日志查询与导出；导出动作写 EXPORT_AUDIT_LOGS")
    void auditLogListAndExport() throws Exception {
        mockMvc.perform(get("/api/admin/bills/export").header("Authorization", adminToken))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/admin/audit-logs").param("action", "EXPORT_BILLS")
                        .header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(org.hamcrest.Matchers.greaterThanOrEqualTo(1)))
                .andExpect(jsonPath("$.data.list[0].action").value("EXPORT_BILLS"));

        byte[] bytes = mockMvc.perform(get("/api/admin/audit-logs/export").param("action", "EXPORT_BILLS")
                        .header("Authorization", adminToken))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        List<List<String>> rows = readWorkbook(bytes);
        assertThat(rows.get(0)).contains("日志ID", "操作人", "动作", "目标", "详情", "时间");
        assertThat(rows.stream().anyMatch(row -> row.contains("EXPORT_BILLS"))).isTrue();

        Integer audits = jdbc.queryForObject(
                "select count(*) from audit_logs where action = 'EXPORT_AUDIT_LOGS' and actor_id = ?",
                Integer.class, ADMIN);
        assertThat(audits).isEqualTo(1);
    }

    @Test
    @DisplayName("导出走权限校验：住户调用各导出端点均 403/1003；非法日期参数 40001")
    void permissionDenied() throws Exception {
        String[] urls = {"/api/admin/bills/export", "/api/admin/payments/export",
                "/api/admin/repair-orders/export", "/api/admin/users/export", "/api/admin/audit-logs/export"};
        for (String url : urls) {
            mockMvc.perform(get(url).header("Authorization", residentToken))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value(1003));
        }
        mockMvc.perform(get("/api/admin/audit-logs/export").param("startDate", "2041/01/01")
                        .header("Authorization", adminToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
    }
}

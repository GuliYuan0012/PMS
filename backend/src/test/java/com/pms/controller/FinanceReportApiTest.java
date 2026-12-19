package com.pms.controller;

import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.assertj.core.api.Assertions.assertThat;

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

/** 财务报表：按月/小区/收费项目聚合、缴费方式分布、退款汇总、数据范围、导出与权限。 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@TestPropertySource(properties = "app.upload-dir=target/test-uploads")
class FinanceReportApiTest {

    private static final long PROJECT = 11501L;
    private static final long OTHER = 11502L;
    private static final long STAFF = 11505L;
    private static final long ADMIN = 11506L;
    private static final long OWNER = 11507L;

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenProvider tokenProvider;
    @Autowired private JdbcTemplate jdbc;

    private String adminToken;
    private String staffToken;
    private String residentToken;

    @BeforeEach
    void setUp() {
        jdbc.update("INSERT IGNORE INTO permissions (code, module, action, description) VALUES "
                + "('finance:read','finance','read','查看财务报表'),('finance:export','finance','export','导出财务报表')");
        jdbc.update("INSERT IGNORE INTO role_permissions (role, permission_code) VALUES "
                + "('STAFF','finance:read'),('STAFF','finance:export'),('ADMIN','finance:read'),('ADMIN','finance:export')");
        jdbc.update("INSERT IGNORE INTO fee_item (id, name, charge_type, unit_price_fen, enabled) VALUES "
                + "(1, '物业费', 'AREA', 250, 1), (2, '电梯运行费', 'AREA', 80, 1)");
        jdbc.update("INSERT IGNORE INTO project (id, name, address, area, building_count, status) VALUES "
                + "(11501,'财务测试小区','财务路',1000,1,'ENABLED'), (11502,'财务测试小区B','财务路',1000,1,'ENABLED')");
        jdbc.update("INSERT IGNORE INTO house (id, project_id, building_no, unit_no, room_no, area, status) VALUES "
                + "(11501, 11501, '财栋', '1', '101', 100, 'OCCUPIED'), "
                + "(11502, 11501, '财栋', '1', '102', 100, 'OCCUPIED'), "
                + "(11503, 11502, '财栋B', '1', '101', 100, 'OCCUPIED')");
        jdbc.update("INSERT IGNORE INTO sys_user (id, phone, password, real_name, user_type, staff_role, status, project_id, created_at) "
                + "VALUES (?, '13900011505', 'x', '财务测试员工', 'STAFF', 'MANAGER', 'ACTIVE', ?, NOW())", STAFF, PROJECT);
        jdbc.update("INSERT IGNORE INTO sys_user (id, phone, password, real_name, user_type, status, created_at) VALUES "
                + "(?, '13900011506', 'x', '财务测试超管', 'ADMIN', 'ACTIVE', NOW()), "
                + "(11507, '13900011507', 'x', '财务测试业主', 'RESIDENT', 'ACTIVE', NOW())", ADMIN);

        // 账单：项目 11501：2026-01 物业费 10000（部分缴 4000）；2026-01 电梯费 5000；2026-02 物业费 10000
        jdbc.update("INSERT INTO bill (id, house_id, fee_item_id, `period`, amount_fen, paid_fen, snapshot_area, snapshot_price_fen, due_date, status) VALUES "
                + "(11501, 11501, 1, '2026-01', 10000, 4000, 100, 250, '2026-01-31', 'PARTIAL'), "
                + "(11502, 11502, 2, '2026-01', 5000, 0, 100, 80, '2026-01-31', 'PENDING'), "
                + "(11503, 11501, 1, '2026-02', 10000, 10000, 100, 250, '2026-02-28', 'PAID'), "
                + "(11504, 11503, 1, '2026-01', 20000, 0, 100, 250, '2026-01-31', 'PENDING')");
        // 成功支付：微信 4000（11501-01）、支付宝 10000（11503-02）、现金 20000（他小区）
        jdbc.update("INSERT INTO payment (id, bill_id, payer_id, channel, trade_no, amount_fen, status, paid_at, remark) VALUES "
                + "(11501, 11501, 11507, 'WECHAT', 'FIN-T-1', 4000, 'SUCCESS', NOW(), '缴费'), "
                + "(11502, 11503, 11507, 'ALIPAY', 'FIN-T-2', 10000, 'SUCCESS', NOW(), '缴费'), "
                + "(11503, 11504, 11507, 'CASH', 'FIN-T-3', 20000, 'SUCCESS', NOW(), '缴费'), "
                + "(11504, 11501, 11507, 'CASH', 'RF-T-1', 1500, 'REFUNDED', NOW(), '余额退款 account:1'), "
                + "(11505, 11503, 11507, 'BANK', 'RF-T-2', 500, 'REFUNDED', NOW(), '装修押金退还 renovation_record:1')");
        // 退款发生在 2026-02
        jdbc.update("UPDATE payment SET created_at = '2026-02-10 10:00:00' WHERE id = 11504");
        jdbc.update("UPDATE payment SET created_at = '2026-02-15 09:00:00' WHERE id = 11505");

        adminToken = "Bearer " + tokenProvider.createToken(new UserPrincipal(ADMIN, "13900011506", "ADMIN", null));
        staffToken = "Bearer " + tokenProvider.createToken(new UserPrincipal(STAFF, "13900011505", "STAFF", "MANAGER"));
        residentToken = "Bearer " + tokenProvider.createToken(new UserPrincipal(OWNER, "13900011507", "RESIDENT", null));
    }

    @Test
    @DisplayName("聚合口径：应收 25000 / 实收 14000 / 欠费 11000；按月/收费项目；渠道分布；退款汇总")
    void reportNumbers() throws Exception {
        mockMvc.perform(get("/api/admin/finance/report")
                        .param("projectId", String.valueOf(PROJECT))
                        .param("startMonth", "2026-01").param("endMonth", "2026-02")
                        .header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.range.projectId").value(PROJECT))
                .andExpect(jsonPath("$.data.summary.receivableFen").value(25000))
                .andExpect(jsonPath("$.data.summary.receivedFen").value(14000))
                .andExpect(jsonPath("$.data.summary.arrearsFen").value(11000))
                .andExpect(jsonPath("$.data.summary.collectionRate").value(56.0))
                .andExpect(jsonPath("$.data.summary.refundFen").value(2000))
                .andExpect(jsonPath("$.data.summary.refundCount").value(2))
                // 按月
                .andExpect(jsonPath("$.data.monthly[0].month").value("2026-01"))
                .andExpect(jsonPath("$.data.monthly[0].receivableFen").value(15000))
                .andExpect(jsonPath("$.data.monthly[0].receivedFen").value(4000))
                .andExpect(jsonPath("$.data.monthly[0].arrearsFen").value(11000))
                .andExpect(jsonPath("$.data.monthly[0].collectionRate").value(26.67))
                .andExpect(jsonPath("$.data.monthly[1].month").value("2026-02"))
                .andExpect(jsonPath("$.data.monthly[1].receivableFen").value(10000))
                .andExpect(jsonPath("$.data.monthly[1].receivedFen").value(10000))
                .andExpect(jsonPath("$.data.monthly[1].collectionRate").value(100.0))
                // 按收费项目
                .andExpect(jsonPath("$.data.byFeeItem[?(@.feeName == '物业费')].receivableFen").value(hasItem(20000)))
                .andExpect(jsonPath("$.data.byFeeItem[?(@.feeName == '物业费')].receivedFen").value(hasItem(14000)))
                .andExpect(jsonPath("$.data.byFeeItem[?(@.feeName == '物业费')].arrearsFen").value(hasItem(6000)))
                .andExpect(jsonPath("$.data.byFeeItem[?(@.feeName == '电梯运行费')].receivableFen").value(hasItem(5000)))
                .andExpect(jsonPath("$.data.byFeeItem[?(@.feeName == '电梯运行费')].receivedFen").value(hasItem(0)))
                // 缴费方式分布（固定四项顺序：现金/微信/支付宝/转账）
                .andExpect(jsonPath("$.data.channelDistribution[0].name").value("现金"))
                .andExpect(jsonPath("$.data.channelDistribution[0].amountFen").value(0))
                .andExpect(jsonPath("$.data.channelDistribution[1].name").value("微信"))
                .andExpect(jsonPath("$.data.channelDistribution[1].count").value(1))
                .andExpect(jsonPath("$.data.channelDistribution[1].amountFen").value(4000))
                .andExpect(jsonPath("$.data.channelDistribution[2].name").value("支付宝"))
                .andExpect(jsonPath("$.data.channelDistribution[2].amountFen").value(10000))
                .andExpect(jsonPath("$.data.channelDistribution[3].name").value("转账"))
                // 退款汇总
                .andExpect(jsonPath("$.data.refund.byMonth[0].month").value("2026-02"))
                .andExpect(jsonPath("$.data.refund.byMonth[0].amountFen").value(2000))
                .andExpect(jsonPath("$.data.refund.byScene[?(@.scene == '余额退款')].amountFen").value(hasItem(1500)))
                .andExpect(jsonPath("$.data.refund.byScene[?(@.scene == '装修押金')].amountFen").value(hasItem(500)))
                .andExpect(jsonPath("$.data.refund.byChannel[?(@.channel == 'CASH')].amountFen").value(hasItem(1500)));
    }

    @Test
    @DisplayName("数据范围：员工按本小区隔离（请求他小区被收敛）；超管可看全部（按小区分组）")
    void scopeIsolation() throws Exception {
        mockMvc.perform(get("/api/admin/finance/report")
                        .param("projectId", String.valueOf(OTHER))
                        .param("startMonth", "2026-01").param("endMonth", "2026-02")
                        .header("Authorization", staffToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.range.projectId").value(PROJECT))
                .andExpect(jsonPath("$.data.summary.receivableFen").value(25000))
                .andExpect(jsonPath("$.data.byProject.length()").value(1))
                .andExpect(jsonPath("$.data.byProject[0].projectName").value("财务测试小区"));

        mockMvc.perform(get("/api/admin/finance/report")
                        .param("startMonth", "2026-01").param("endMonth", "2026-02")
                        .header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.summary.receivableFen").value(45000))
                .andExpect(jsonPath("$.data.summary.receivedFen").value(34000))
                .andExpect(jsonPath("$.data.byProject.length()").value(2))
                .andExpect(jsonPath("$.data.monthlyByProject[?(@.month == '2026-01')].receivableFen").value(hasItem(15000)))
                .andExpect(jsonPath("$.data.monthlyByProject[?(@.month == '2026-01')].receivableFen").value(hasItem(20000)))
                .andExpect(jsonPath("$.data.monthlyByFeeItem[?(@.feeName == '物业费')].receivableFen").value(hasItem(30000)));
    }

    @Test
    @DisplayName("导出：多工作表 xlsx、时间戳文件名、内容正确、写 EXPORT_FINANCE_REPORT 审计")
    void exportReport() throws Exception {
        MvcResult r = mockMvc.perform(get("/api/admin/finance/report/export")
                        .param("projectId", String.valueOf(PROJECT))
                        .param("startMonth", "2026-01").param("endMonth", "2026-02")
                        .header("Authorization", staffToken))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(r.getResponse().getContentType()).contains("spreadsheetml.sheet");
        assertThat(r.getResponse().getHeader("Content-Disposition"))
                .matches("attachment; filename=\"finance-report_\\d{8}_\\d{6}\\.xlsx\"");

        List<String> sheetNames = new ArrayList<>();
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(r.getResponse().getContentAsByteArray()))) {
            for (int i = 0; i < wb.getNumberOfSheets(); i++) {
                sheetNames.add(wb.getSheetName(i));
            }
            assertThat(sheetNames).contains("月度汇总", "按小区", "按收费项目", "缴费方式分布",
                    "退款汇总", "退款场景", "退款渠道");
            Sheet monthSheet = wb.getSheet("月度汇总");
            Row head = monthSheet.getRow(0);
            assertThat(head.getCell(0).getStringCellValue()).isEqualTo("账期");
            Row jan = monthSheet.getRow(1);
            assertThat(jan.getCell(0).getStringCellValue()).isEqualTo("2026-01");
            assertThat(jan.getCell(1).getStringCellValue()).isEqualTo("150.00");
            assertThat(jan.getCell(2).getStringCellValue()).isEqualTo("40.00");
            assertThat(jan.getCell(3).getStringCellValue()).isEqualTo("110.00");
            assertThat(jan.getCell(4).getStringCellValue()).isEqualTo("26.67");

            Sheet channelSheet = wb.getSheet("缴费方式分布");
            List<String> channelNames = new ArrayList<>();
            for (int i = 1; i <= channelSheet.getLastRowNum(); i++) {
                channelNames.add(channelSheet.getRow(i).getCell(0).getStringCellValue());
            }
            assertThat(channelNames).containsExactly("现金", "微信", "支付宝", "转账");
        }

        Integer audits = jdbc.queryForObject(
                "select count(*) from audit_logs where action = 'EXPORT_FINANCE_REPORT' and actor_id = ?",
                Integer.class, STAFF);
        assertThat(audits).isEqualTo(1);
        String detail = jdbc.queryForObject(
                "select detail_json from audit_logs where action = 'EXPORT_FINANCE_REPORT' order by id desc limit 1",
                String.class);
        assertThat(detail).contains("startMonth=2026-01").contains("endMonth=2026-02");
    }

    @Test
    @DisplayName("权限与参数校验：住户 403；非法月份 40001；开始晚于结束 40001")
    void permissionAndValidation() throws Exception {
        mockMvc.perform(get("/api/admin/finance/report").header("Authorization", residentToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));
        mockMvc.perform(get("/api/admin/finance/report/export").header("Authorization", residentToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));

        mockMvc.perform(get("/api/admin/finance/report").param("startMonth", "2026/01")
                        .header("Authorization", adminToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));

        mockMvc.perform(get("/api/admin/finance/report").param("startMonth", "2026-03").param("endMonth", "2026-01")
                        .header("Authorization", adminToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
    }
}

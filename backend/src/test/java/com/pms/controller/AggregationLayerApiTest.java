package com.pms.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pms.common.BizException;
import com.pms.security.UserPrincipal;
import com.pms.service.AggregationQueryService;
import com.pms.service.ConfigService;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Transactional;

/** 公共聚合查询层：权限过滤统一在本层（Scope 解析）、按小区/时间/维度复用、响应数据口径不变。 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@TestPropertySource(properties = "app.upload-dir=target/test-uploads")
class AggregationLayerApiTest {

    private static final long PROJECT_A = 12701L;
    private static final long PROJECT_B = 12702L;
    private static final long STAFF_ID = 12705L;
    private static final long ADMIN_ID = 12706L;

    @Autowired private AggregationQueryService aggregation;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ConfigService configService;

    @BeforeEach
    void setUp() {
        jdbc.update("INSERT IGNORE INTO project (id, name, address, area, building_count, status) VALUES "
                + "(12701,'聚合小区A','A路',1000,1,'ENABLED'), (12702,'聚合小区B','B路',1000,1,'ENABLED')");
        jdbc.update("INSERT IGNORE INTO house (id, project_id, building_no, unit_no, room_no, area, status) VALUES "
                + "(12701, 12701, 'A1', '1', '101', 90, 'OCCUPIED'), (12702, 12702, 'B1', '1', '101', 90, 'OCCUPIED')");
        jdbc.update("INSERT IGNORE INTO sys_user (id, phone, password, real_name, user_type, staff_role, status, project_id, created_at) "
                + "VALUES (?, '13900012705', 'x', '聚合测试员工', 'STAFF', 'MANAGER', 'ACTIVE', ?, NOW()), "
                + "(?, '13900012706', 'x', '聚合测试超管', 'ADMIN', NULL, 'ACTIVE', ?, NOW())",
                STAFF_ID, PROJECT_A, ADMIN_ID, PROJECT_A);
        jdbc.update("INSERT IGNORE INTO fee_item (id, name, charge_type, unit_price_fen, enabled) "
                + "VALUES (12701, '聚合测试费', 'AREA', 100, 1)");
        jdbc.update("INSERT INTO bill (id, house_id, fee_item_id, `period`, amount_fen, paid_fen, snapshot_area, snapshot_price_fen, due_date, status) VALUES "
                + "(12701, 12701, 12701, '2026-01', 10000, 4000, 90, 100, '2026-01-31', 'PENDING'), "
                + "(12702, 12702, 12701, '2026-01', 20000, 20000, 90, 100, '2026-01-31', 'PAID')");
        jdbc.update("INSERT INTO payment (id, bill_id, payer_id, channel, trade_no, amount_fen, status, paid_at, remark) VALUES "
                + "(12701, 12701, 12705, 'WECHAT', 'AGG-T-1', 4000, 'SUCCESS', NOW(), '聚合测试'), "
                + "(12702, 12702, 12705, 'ALIPAY', 'AGG-T-2', 20000, 'SUCCESS', NOW(), '聚合测试')");
        jdbc.update("UPDATE sys_config SET config_value = 'false' WHERE config_key = 'security.datascope.admin-filtered'");
        configService.reloadAll();
    }

    @AfterEach
    void cleanup() {
        SecurityContextHolder.clearContext();
        jdbc.update("UPDATE sys_config SET config_value = 'false' WHERE config_key = 'security.datascope.admin-filtered'");
        configService.reloadAll();
    }

    private void auth(long userId, String role) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                new UserPrincipal(userId, "1390000" + userId, role, "STAFF".equals(role) ? "MANAGER" : null),
                null, List.of(new SimpleGrantedAuthority("dashboard:read"))));
    }

    @Test
    @DisplayName("Scope 解析：员工强制本小区；超管默认按请求/全部；开启 admin-filtered 后超管强制所属小区")
    void scopeResolvedInCommonLayer() {
        YearMonth jan = YearMonth.of(2026, 1);
        YearMonth mar = YearMonth.of(2026, 3);

        auth(STAFF_ID, "STAFF");
        // 员工请求其它小区也被收敛到本小区（月/日期两种范围）
        assertThat(aggregation.monthScope(PROJECT_B, jan, mar).projectId()).isEqualTo(PROJECT_A);
        assertThat(aggregation.dateScope(PROJECT_B, LocalDate.of(2026, 1, 1), LocalDate.of(2026, 3, 31)).projectId())
                .isEqualTo(PROJECT_A);

        auth(ADMIN_ID, "ADMIN");
        // 超管默认：请求值生效；未请求=全部
        assertThat(aggregation.monthScope(PROJECT_B, jan, mar).projectId()).isEqualTo(PROJECT_B);
        assertThat(aggregation.monthScope(null, jan, mar).projectId()).isNull();

        // 开启超管强制过滤后：超管按 sys_user.project_id 收敛
        jdbc.update("UPDATE sys_config SET config_value = 'true' WHERE config_key = 'security.datascope.admin-filtered'");
        configService.reloadAll();
        assertThat(aggregation.monthScope(PROJECT_B, jan, mar).projectId()).isEqualTo(PROJECT_A);

        // 非法时间范围统一 40001
        assertThatThrownBy(() -> aggregation.monthScope(PROJECT_A, mar, jan))
                .isInstanceOf(BizException.class)
                .satisfies(e -> assertThat(((BizException) e).getCode()).isEqualTo(40001));
    }

    @Test
    @DisplayName("聚合查询权限过滤：员工只见本小区数据；超管请求全部时合并两个小区")
    void aggregateRowsFilteredByScope() {
        YearMonth jan = YearMonth.of(2026, 1);
        auth(STAFF_ID, "STAFF");

        AggregationQueryService.MonthScope staffScope = aggregation.monthScope(PROJECT_B, jan, jan);
        assertThat(staffScope.projectId()).isEqualTo(PROJECT_A);
        assertThat(sumAmount(aggregation.receivableRows(staffScope))).isEqualTo(10000);
        assertThat(sumAmount(aggregation.receivedRows(staffScope))).isEqualTo(4000);
        assertThat(sumAmount(aggregation.channelRows(staffScope))).isEqualTo(4000);
        assertThat(aggregation.dashboardReceivableByMonth(staffScope)).containsEntry("2026-01", 10000L);
        assertThat(aggregation.dashboardPaidByMonth(staffScope)).containsEntry("2026-01", 4000L);
        assertThat(((Number) aggregation.arrearsSummary(staffScope).get("totalFen")).longValue()).isEqualTo(6000);

        auth(ADMIN_ID, "ADMIN");
        AggregationQueryService.MonthScope allScope = aggregation.monthScope(null, jan, jan);
        assertThat(allScope.projectId()).isNull();
        assertThat(sumAmount(aggregation.receivableRows(allScope))).isEqualTo(30000);
        assertThat(sumAmount(aggregation.receivedRows(allScope))).isEqualTo(24000);
        assertThat(sumAmount(aggregation.channelRows(allScope))).isEqualTo(24000);
        assertThat(aggregation.dashboardReceivableByMonth(allScope)).containsEntry("2026-01", 30000L);
        assertThat(((Number) aggregation.arrearsSummary(allScope).get("totalFen")).longValue()).isEqualTo(6000);
    }

    private long sumAmount(List<Map<String, Object>> rows) {
        long sum = 0;
        for (Map<String, Object> r : rows) {
            Object v = r.get("amt");
            if (v != null) {
                sum += ((Number) v).longValue();
            }
        }
        return sum;
    }
}

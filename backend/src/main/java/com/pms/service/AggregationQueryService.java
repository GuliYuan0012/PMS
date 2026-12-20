package com.pms.service;

import com.pms.common.BizException;
import com.pms.common.ErrorCode;
import com.pms.security.DataScopeService;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * 公共聚合查询层：按「小区 + 时间范围 + 维度」提供只读聚合数据，供财务报表与经营看板复用。
 *
 * <p>权限过滤统一在本层完成：Scope 由 {@link DataScopeService#resolveProjectFilter(Long)} 解析，
 * 所有 SQL 的项目过滤条件只在这里拼接；报表/看板服务不再直接依赖 DataScopeService 或手写 project_id 条件。
 * 同时保留原有口径（应收排除 VOID、实收取 SUCCESS/COMPLETED、按账单账期归集）与索引提示。
 */
@Service
public class AggregationQueryService {

    private final JdbcTemplate jdbc;
    private final DataScopeService dataScopeService;

    public AggregationQueryService(JdbcTemplate jdbc, DataScopeService dataScopeService) {
        this.jdbc = jdbc;
        this.dataScopeService = dataScopeService;
    }

    /** 月度范围（财务报表/看板按月口径）。 */
    public record MonthScope(Long projectId, YearMonth start, YearMonth end) {
        public String startMonth() {
            return start.toString();
        }

        public String endMonth() {
            return end.toString();
        }

        public String projectFilter() {
            return projectId == null ? "all" : String.valueOf(projectId);
        }
    }

    /** 日期范围（看板按日/月混合口径）。 */
    public record DateScope(Long projectId, LocalDate start, LocalDate end) {
        public LocalDateTime startTime() {
            return start.atStartOfDay();
        }

        public LocalDateTime endTime() {
            return end.plusDays(1).atStartOfDay();
        }

        public String startMonth() {
            return start.toString().substring(0, 7);
        }

        public String endMonth() {
            return end.toString().substring(0, 7);
        }
    }

    // ---------------- 范围解析（唯一权限过滤入口） ----------------

    public MonthScope monthScope(Long requestedProjectId, YearMonth start, YearMonth end) {
        if (start.isAfter(end)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "开始时间不能晚于结束时间");
        }
        return new MonthScope(dataScopeService.resolveProjectFilter(requestedProjectId), start, end);
    }

    public DateScope dateScope(Long requestedProjectId, LocalDate start, LocalDate end) {
        if (start.isAfter(end)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "开始时间不能晚于结束时间");
        }
        return new DateScope(dataScopeService.resolveProjectFilter(requestedProjectId), start, end);
    }

    public MonthScope toMonthScope(DateScope scope) {
        return new MonthScope(scope.projectId(), YearMonth.from(scope.start()), YearMonth.from(scope.end()));
    }

    public void validateProject(Long projectId) {
        if (projectId != null) {
            Integer exists = jdbc.queryForObject(
                    "select count(*) from project where id = ? and deleted = 0", Integer.class, projectId);
            if (exists == null || exists == 0) {
                throw new BizException(ErrorCode.NOT_FOUND, "小区不存在");
            }
        }
    }

    /** 统一的项目过滤片段（权限过滤只在这里拼接）。 */
    private String projectFilter(String column, MonthScope scope, List<Object> args) {
        if (scope.projectId() == null) {
            return "";
        }
        args.add(scope.projectId());
        return " and " + column + " = ?";
    }

    private String projectFilter(String column, DateScope scope, List<Object> args) {
        if (scope.projectId() == null) {
            return "";
        }
        args.add(scope.projectId());
        return " and " + column + " = ?";
    }

    // ---------------- 财务口径：应收/实收明细（按月 × 小区 × 收费项目） ----------------

    /** 应收（排除 VOID），维度：账期 × 小区 × 收费项目。 */
    public List<Map<String, Object>> receivableRows(MonthScope scope) {
        List<Object> args = new ArrayList<>();
        args.add(scope.startMonth());
        args.add(scope.endMonth());
        String sql = "select b.`period` as m, h.project_id as pid, pj.name as pname, b.fee_item_id as fid, "
                + "f.name as fname, sum(b.amount_fen) as amt "
                + "from bill b USE INDEX (idx_bill_period_project) "
                + "join house h on h.id = b.house_id "
                + "left join project pj on pj.id = h.project_id "
                + "left join fee_item f on f.id = b.fee_item_id "
                + "where b.`period` between ? and ?" + projectFilter("h.project_id", scope, args)
                + " and b.status <> 'VOID' "
                + "group by b.`period`, h.project_id, pj.name, b.fee_item_id, f.name";
        return jdbc.queryForList(sql, args.toArray());
    }

    /** 实收（SUCCESS/COMPLETED，按账单账期），维度：账期 × 小区 × 收费项目。 */
    public List<Map<String, Object>> receivedRows(MonthScope scope) {
        List<Object> args = new ArrayList<>();
        args.add(scope.startMonth());
        args.add(scope.endMonth());
        String sql = "select b.`period` as m, h.project_id as pid, pj.name as pname, b.fee_item_id as fid, "
                + "f.name as fname, sum(p.amount_fen) as amt "
                + "from payment p USE INDEX (idx_payment_bill) "
                + "join bill b on b.id = p.bill_id join house h on h.id = b.house_id "
                + "left join project pj on pj.id = h.project_id "
                + "left join fee_item f on f.id = b.fee_item_id "
                + "where p.status in ('SUCCESS','COMPLETED') and b.`period` between ? and ?"
                + projectFilter("h.project_id", scope, args)
                + " group by b.`period`, h.project_id, pj.name, b.fee_item_id, f.name";
        return jdbc.queryForList(sql, args.toArray());
    }

    /** 缴费方式分布（成功支付按 channel），维度：渠道。 */
    public List<Map<String, Object>> channelRows(MonthScope scope) {
        List<Object> args = new ArrayList<>();
        args.add(scope.startMonth());
        args.add(scope.endMonth());
        String sql = "select p.channel as channel, count(*) as cnt, sum(p.amount_fen) as amt "
                + "from payment p USE INDEX (idx_payment_bill) "
                + "join bill b on b.id = p.bill_id join house h on h.id = b.house_id "
                + "where p.status in ('SUCCESS','COMPLETED') and b.`period` between ? and ?"
                + projectFilter("h.project_id", scope, args)
                + " group by p.channel";
        return jdbc.queryForList(sql, args.toArray());
    }

    /** 退款汇总（REFUNDED 按退款发生月份 × 渠道 × 场景），维度：月/渠道/场景。 */
    public List<Map<String, Object>> refundRows(MonthScope scope) {
        List<Object> args = new ArrayList<>();
        args.add(scope.startMonth());
        args.add(scope.endMonth());
        String sql = "select date_format(p.created_at, '%Y-%m') as m, p.channel as channel, "
                + "case when p.remark like '%装修押金%' then '装修押金' "
                + "     when p.remark like '%余额退款%' or p.remark like '%余额退还%' then '余额退款' "
                + "     when p.remark like '%押金%' then '押金' else '其他' end as scene, "
                + "count(*) as cnt, sum(p.amount_fen) as amt "
                + "from payment p USE INDEX (idx_payment_status_created) "
                + "left join bill b on b.id = p.bill_id left join house h on h.id = b.house_id "
                + "where p.status = 'REFUNDED' and date_format(p.created_at, '%Y-%m') between ? and ?"
                + projectFilter("h.project_id", scope, args)
                + " group by m, p.channel, scene";
        return jdbc.queryForList(sql, args.toArray());
    }

    // ---------------- 看板口径：按月收费/欠费（与看板既有口径一致） ----------------

    /** 看板应收（按月汇总；保持看板原口径，不额外排除 VOID）。 */
    public Map<String, Long> dashboardReceivableByMonth(MonthScope scope) {
        List<Object> args = new ArrayList<>();
        args.add(scope.startMonth());
        args.add(scope.endMonth());
        String sql = "select b.`period` as m, sum(b.amount_fen) as v "
                + "from bill b join house h on h.id = b.house_id "
                + "where b.`period` between ? and ?" + projectFilter("h.project_id", scope, args)
                + " group by b.`period` order by b.`period`";
        return toMonthMap(jdbc.queryForList(sql, args.toArray()));
    }

    /** 看板实收（按月汇总，按账单账期）。 */
    public Map<String, Long> dashboardPaidByMonth(MonthScope scope) {
        List<Object> args = new ArrayList<>();
        args.add(scope.startMonth());
        args.add(scope.endMonth());
        String sql = "select b.`period` as m, sum(p.amount_fen) as v "
                + "from payment p join bill b on b.id = p.bill_id join house h on h.id = b.house_id "
                + "where p.status in ('SUCCESS','COMPLETED') and b.`period` between ? and ?"
                + projectFilter("h.project_id", scope, args)
                + " group by b.`period` order by b.`period`";
        return toMonthMap(jdbc.queryForList(sql, args.toArray()));
    }

    private Map<String, Long> toMonthMap(List<Map<String, Object>> rows) {
        Map<String, Long> out = new LinkedHashMap<>();
        for (Map<String, Object> r : rows) {
            out.put(String.valueOf(r.get("m")), ((Number) r.get("v")).longValue());
        }
        return out;
    }

    /** 欠费汇总（待缴/逾期账单的 amount-paid），维度：汇总/状态/小区。 */
    public Map<String, Object> arrearsSummary(MonthScope scope) {
        String base = " from bill b join house h on h.id = b.house_id"
                + " where b.status in ('PENDING','OVERDUE') and b.`period` between ? and ?";
        List<Object> args = new ArrayList<>();
        args.add(scope.startMonth());
        args.add(scope.endMonth());
        base += projectFilter("h.project_id", scope, args);

        Map<String, Object> totalRow = jdbc.queryForMap(
                "select coalesce(sum(b.amount_fen - b.paid_fen), 0) as fen, count(distinct b.house_id) as houses" + base,
                args.toArray());
        List<Map<String, Object>> byStatus = jdbc.queryForList(
                "select b.status as name, coalesce(sum(b.amount_fen - b.paid_fen), 0) as value"
                        + base + " group by b.status", args.toArray());
        List<Object> projectArgs = new ArrayList<>();
        projectArgs.add(scope.startMonth());
        projectArgs.add(scope.endMonth());
        String projectSql = "select coalesce(p.name, '未分配小区') as name, coalesce(sum(b.amount_fen - b.paid_fen), 0) as value "
                + "from bill b join house h on h.id = b.house_id left join project p on p.id = h.project_id"
                + " where b.status in ('PENDING','OVERDUE') and b.`period` between ? and ?"
                + projectFilter("h.project_id", scope, projectArgs)
                + " group by h.project_id, p.name order by value desc";
        List<Map<String, Object>> byProject = jdbc.queryForList(projectSql, projectArgs.toArray());
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("totalFen", ((Number) totalRow.get("fen")).longValue());
        out.put("houses", ((Number) totalRow.get("houses")).intValue());
        out.put("byStatus", byStatus);
        out.put("byProject", byProject);
        return out;
    }

    // ---------------- 看板口径：工单 / 评价（按日期范围） ----------------

    public List<Map<String, Object>> orderMonthlyRows(DateScope scope) {
        List<Object> args = new ArrayList<>();
        args.add(scope.startTime());
        args.add(scope.endTime());
        String sql = "select date_format(o.created_at, '%Y-%m') as m, count(*) as total, "
                + "sum(case when o.status in ('COMPLETED','CLOSED') then 1 else 0 end) as completed, "
                + "avg(case when o.status in ('COMPLETED','CLOSED') then "
                + "  timestampdiff(minute, o.created_at, coalesce(o.completed_at, "
                + "    (select max(l.created_at) from repair_order_log l "
                + "      where l.order_id = o.id and l.to_status in ('COMPLETED','CLOSED')))) end) / 60 as avg_hours "
                + "from repair_order o join house h on h.id = o.house_id "
                + "where o.created_at >= ? and o.created_at < ?" + projectFilter("h.project_id", scope, args)
                + " group by date_format(o.created_at, '%Y-%m') order by m";
        return jdbc.queryForList(sql, args.toArray());
    }

    public Map<String, Object> ratingTotals(DateScope scope) {
        List<Object> args = new ArrayList<>();
        args.add(scope.startTime());
        args.add(scope.endTime());
        String sql = "select coalesce(avg(r.rating), 0) as avg_rating, count(*) as cnt "
                + "from repair_review r join repair_order o on o.id = r.order_id join house h on h.id = o.house_id "
                + "where r.created_at >= ? and r.created_at < ?" + projectFilter("h.project_id", scope, args);
        return jdbc.queryForMap(sql, args.toArray());
    }

    public List<Map<String, Object>> ratingDistributionRows(DateScope scope) {
        List<Object> args = new ArrayList<>();
        args.add(scope.startTime());
        args.add(scope.endTime());
        String sql = "select r.rating as rating, count(*) as cnt "
                + "from repair_review r join repair_order o on o.id = r.order_id join house h on h.id = o.house_id "
                + "where r.created_at >= ? and r.created_at < ?" + projectFilter("h.project_id", scope, args)
                + " group by r.rating";
        return jdbc.queryForList(sql, args.toArray());
    }

    public List<Map<String, Object>> ratingMonthlyRows(DateScope scope) {
        List<Object> args = new ArrayList<>();
        args.add(scope.startTime());
        args.add(scope.endTime());
        String sql = "select date_format(r.created_at, '%Y-%m') as m, avg(r.rating) as v "
                + "from repair_review r join repair_order o on o.id = r.order_id join house h on h.id = o.house_id "
                + "where r.created_at >= ? and r.created_at < ?" + projectFilter("h.project_id", scope, args)
                + " group by date_format(r.created_at, '%Y-%m') order by m";
        return jdbc.queryForList(sql, args.toArray());
    }
}

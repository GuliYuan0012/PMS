package com.pms.service;

import com.pms.common.BizException;
import com.pms.security.DataScopeService;
import com.pms.common.ErrorCode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 经营看板聚合查询（只读）：收费率、欠费、工单、评价。 */
@Service
public class DashboardService {

    private final JdbcTemplate jdbc;
    private final DataScopeService dataScopeService;

    public DashboardService(JdbcTemplate jdbc, DataScopeService dataScopeService) {
        this.jdbc = jdbc;
        this.dataScopeService = dataScopeService;
    }

    /**
     * @param projectId 小区ID（为空表示全部小区）
     * @param startDate 开始日期 yyyy-MM-dd（默认 5 个月前 1 号）
     * @param endDate   结束日期 yyyy-MM-dd（默认今天）
     */
    @Transactional(readOnly = true)
    public Map<String, Object> overview(Long projectId, String startDate, String endDate) {
        LocalDate today = LocalDate.now();
        LocalDate start = parseDate(startDate, today.minusMonths(5).withDayOfMonth(1));
        LocalDate end = parseDate(endDate, today);
        if (start.isAfter(end)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "开始日期不能晚于结束日期");
        }
        // 物业员工只能看本小区：把请求参数收敛到自己的小区
        projectId = dataScopeService.resolveProjectFilter(projectId);
        if (projectId != null) {
            Integer exists = jdbc.queryForObject(
                    "select count(*) from project where id = ? and deleted = 0", Integer.class, projectId);
            if (exists == null || exists == 0) {
                throw new BizException(ErrorCode.NOT_FOUND, "小区不存在");
            }
        }
        String startMonth = start.toString().substring(0, 7);
        String endMonth = end.toString().substring(0, 7);
        LocalDateTime startTime = start.atStartOfDay();
        LocalDateTime endTime = end.plusDays(1).atStartOfDay();

        Map<String, Object> result = new LinkedHashMap<>();
        Map<String, Object> range = new LinkedHashMap<>();
        range.put("start", start.toString());
        range.put("end", end.toString());
        range.put("projectId", projectId);
        result.put("range", range);

        Map<String, Object> collection = collection(projectId, startMonth, endMonth);
        Map<String, Object> orders = orders(projectId, startTime, endTime);
        Map<String, Object> rating = rating(projectId, startTime, endTime);
        Map<String, Object> arrears = arrears(projectId, startMonth, endMonth);

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("collectionRate", lastRate(collection));
        summary.put("arrearsTotalFen", arrears.get("totalFen"));
        summary.put("arrearsHouses", arrears.get("houses"));
        summary.put("orderCompletionRate", ((Map<?, ?>) orders.get("overall")).get("completionRate"));
        summary.put("avgHandleHours", ((Map<?, ?>) orders.get("overall")).get("avgHandleHours"));
        summary.put("avgRating", rating.get("avg"));

        result.put("summary", summary);
        result.put("collection", collection);
        result.put("arrears", arrears);
        result.put("orders", orders);
        result.put("rating", rating);
        return result;
    }

    // ---------------- 1. 收费率（按月） ----------------

    private Map<String, Object> collection(Long projectId, String startMonth, String endMonth) {
        String receivableSql = "select b.`period` as m, sum(b.amount_fen) as v "
                + "from bill b join house h on h.id = b.house_id "
                + "where b.`period` between ? and ? and (? is null or h.project_id = ?) "
                + "group by b.`period` order by b.`period`";
        String paidSql = "select b.`period` as m, sum(p.amount_fen) as v "
                + "from payment p join bill b on b.id = p.bill_id join house h on h.id = b.house_id "
                + "where p.status in ('SUCCESS','COMPLETED') "
                + "  and b.`period` between ? and ? and (? is null or h.project_id = ?) "
                + "group by b.`period` order by b.`period`";

        Map<String, Long> receivable = mapLong(jdbc.queryForList(receivableSql, startMonth, endMonth, projectId, projectId));
        Map<String, Long> paid = mapLong(jdbc.queryForList(paidSql, startMonth, endMonth, projectId, projectId));

        List<String> months = new ArrayList<>();
        List<Long> receivableList = new ArrayList<>();
        List<Long> paidList = new ArrayList<>();
        List<Double> rateList = new ArrayList<>();
        for (String m : mergeMonths(receivable.keySet(), paid.keySet())) {
            long r = receivable.getOrDefault(m, 0L);
            long p = paid.getOrDefault(m, 0L);
            months.add(m);
            receivableList.add(r);
            paidList.add(p);
            rateList.add(r <= 0 ? 0d : Math.round(p * 10000.0 / r) / 100.0);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("months", months);
        out.put("receivableFen", receivableList);
        out.put("paidFen", paidList);
        out.put("rate", rateList);
        return out;
    }

    private Double lastRate(Map<String, Object> collection) {
        @SuppressWarnings("unchecked")
        List<Double> rates = (List<Double>) collection.get("rate");
        return rates.isEmpty() ? 0d : rates.get(rates.size() - 1);
    }

    // ---------------- 2. 欠费 ----------------

    private Map<String, Object> arrears(Long projectId, String startMonth, String endMonth) {
        String where = " where b.status in ('PENDING','OVERDUE') and b.`period` between ? and ? "
                + "and (? is null or h.project_id = ?)";
        Object[] args = {startMonth, endMonth, projectId, projectId};

        Map<String, Object> totalRow = jdbc.queryForMap(
                "select coalesce(sum(b.amount_fen - b.paid_fen), 0) as fen, count(distinct b.house_id) as houses "
                        + "from bill b join house h on h.id = b.house_id" + where, args);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("totalFen", ((Number) totalRow.get("fen")).longValue());
        out.put("houses", ((Number) totalRow.get("houses")).intValue());

        List<Map<String, Object>> byStatus = jdbc.queryForList(
                "select b.status as name, coalesce(sum(b.amount_fen - b.paid_fen), 0) as value "
                        + "from bill b join house h on h.id = b.house_id" + where + " group by b.status", args);
        List<Map<String, Object>> statusOut = new ArrayList<>();
        for (Map<String, Object> r : byStatus) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("name", "OVERDUE".equals(r.get("name")) ? "逾期" : "待缴");
            item.put("value", ((Number) r.get("value")).longValue());
            statusOut.add(item);
        }
        out.put("byStatus", statusOut);

        List<Map<String, Object>> byProject = jdbc.queryForList(
                "select coalesce(p.name, '未分配小区') as name, coalesce(sum(b.amount_fen - b.paid_fen), 0) as value "
                        + "from bill b join house h on h.id = b.house_id left join project p on p.id = h.project_id"
                        + where + " group by h.project_id, p.name order by value desc", args);
        out.put("byProject", byProject);
        return out;
    }

    // ---------------- 3. 工单 ----------------

    private Map<String, Object> orders(Long projectId, LocalDateTime startTime, LocalDateTime endTime) {
        String sql = "select date_format(o.created_at, '%Y-%m') as m, count(*) as total, "
                + "sum(case when o.status in ('COMPLETED','CLOSED') then 1 else 0 end) as completed, "
                + "avg(case when o.status in ('COMPLETED','CLOSED') then "
                + "  timestampdiff(minute, o.created_at, coalesce(o.completed_at, "
                + "    (select max(l.created_at) from repair_order_log l "
                + "      where l.order_id = o.id and l.to_status in ('COMPLETED','CLOSED')))) end) / 60 as avg_hours "
                + "from repair_order o join house h on h.id = o.house_id "
                + "where o.created_at >= ? and o.created_at < ? and (? is null or h.project_id = ?) "
                + "group by date_format(o.created_at, '%Y-%m') order by m";
        List<Map<String, Object>> rows = jdbc.queryForList(sql, startTime, endTime, projectId, projectId);

        List<String> months = new ArrayList<>();
        List<Long> totalList = new ArrayList<>();
        List<Long> completedList = new ArrayList<>();
        List<Double> rateList = new ArrayList<>();
        List<Double> hoursList = new ArrayList<>();
        long totalAll = 0;
        long completedAll = 0;
        double hoursWeighted = 0;
        for (Map<String, Object> r : rows) {
            String m = (String) r.get("m");
            long total = ((Number) r.get("total")).longValue();
            long completed = ((Number) r.get("completed")).longValue();
            double avgHours = r.get("avg_hours") == null ? 0d : ((Number) r.get("avg_hours")).doubleValue();
            months.add(m);
            totalList.add(total);
            completedList.add(completed);
            rateList.add(total <= 0 ? 0d : Math.round(completed * 10000.0 / total) / 100.0);
            hoursList.add(Math.round(avgHours * 100.0) / 100.0);
            totalAll += total;
            completedAll += completed;
            hoursWeighted += avgHours * completed;
        }
        Map<String, Object> overall = new LinkedHashMap<>();
        overall.put("total", totalAll);
        overall.put("completed", completedAll);
        overall.put("completionRate", totalAll <= 0 ? 0d : Math.round(completedAll * 10000.0 / totalAll) / 100.0);
        overall.put("avgHandleHours", completedAll <= 0 ? 0d : Math.round(hoursWeighted / completedAll * 100.0) / 100.0);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("months", months);
        out.put("total", totalList);
        out.put("completed", completedList);
        out.put("completionRate", rateList);
        out.put("avgHandleHours", hoursList);
        out.put("overall", overall);
        return out;
    }

    // ---------------- 4. 评价 ----------------

    private Map<String, Object> rating(Long projectId, LocalDateTime startTime, LocalDateTime endTime) {
        String base = "from repair_review r join repair_order o on o.id = r.order_id join house h on h.id = o.house_id "
                + "where r.created_at >= ? and r.created_at < ? and (? is null or h.project_id = ?)";
        Object[] args = {startTime, endTime, projectId, projectId};

        Map<String, Object> totalRow = jdbc.queryForMap(
                "select coalesce(avg(r.rating), 0) as avg_rating, count(*) as cnt " + base, args);

        List<Map<String, Object>> distRows = jdbc.queryForList(
                "select r.rating as rating, count(*) as cnt " + base + " group by r.rating", args);
        Map<Integer, Long> dist = new LinkedHashMap<>();
        for (int i = 5; i >= 1; i--) {
            dist.put(i, 0L);
        }
        for (Map<String, Object> r : distRows) {
            dist.put(((Number) r.get("rating")).intValue(), ((Number) r.get("cnt")).longValue());
        }
        List<Map<String, Object>> distribution = new ArrayList<>();
        for (Map.Entry<Integer, Long> e : dist.entrySet()) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("name", e.getKey() + "星");
            item.put("value", e.getValue());
            distribution.add(item);
        }

        List<Map<String, Object>> monthly = jdbc.queryForList(
                "select date_format(r.created_at, '%Y-%m') as m, avg(r.rating) as v " + base
                        + " group by date_format(r.created_at, '%Y-%m') order by m", args);
        List<String> months = new ArrayList<>();
        List<Double> averages = new ArrayList<>();
        for (Map<String, Object> r : monthly) {
            months.add((String) r.get("m"));
            averages.add(Math.round(((Number) r.get("v")).doubleValue() * 100.0) / 100.0);
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("avg", Math.round(((Number) totalRow.get("avg_rating")).doubleValue() * 100.0) / 100.0);
        out.put("count", ((Number) totalRow.get("cnt")).intValue());
        out.put("distribution", distribution);
        out.put("months", months);
        out.put("monthlyAvg", averages);
        return out;
    }

    // ---------------- 工具 ----------------

    private LocalDate parseDate(String text, LocalDate def) {
        if (text == null || text.isBlank()) {
            return def;
        }
        try {
            return LocalDate.parse(text.trim());
        } catch (Exception e) {
            throw new BizException(ErrorCode.PARAM_INVALID, "日期格式应为 yyyy-MM-dd：" + text);
        }
    }

    private Map<String, Long> mapLong(List<Map<String, Object>> rows) {
        Map<String, Long> map = new LinkedHashMap<>();
        for (Map<String, Object> r : rows) {
            Object m = r.get("m");
            Object v = r.get("v");
            if (m != null) {
                map.put(String.valueOf(m), v == null ? 0L : ((Number) v).longValue());
            }
        }
        return map;
    }

    private List<String> mergeMonths(java.util.Set<String> a, java.util.Set<String> b) {
        java.util.TreeSet<String> all = new java.util.TreeSet<>(a);
        all.addAll(b);
        return new ArrayList<>(all);
    }
}
package com.pms.service;

import com.pms.common.BizException;
import com.pms.common.ErrorCode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 经营看板聚合查询（只读）：收费率、欠费、工单、评价。 */
@Service
public class DashboardService {

    private final AggregationQueryService aggregation;

    public DashboardService(AggregationQueryService aggregation) {
        this.aggregation = aggregation;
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
        // 权限过滤统一在公共聚合层解析（员工强制本小区，超管按配置）
        AggregationQueryService.DateScope scope = aggregation.dateScope(projectId, start, end);
        aggregation.validateProject(scope.projectId());
        AggregationQueryService.MonthScope monthScope = aggregation.toMonthScope(scope);

        Map<String, Object> result = new LinkedHashMap<>();
        Map<String, Object> range = new LinkedHashMap<>();
        range.put("start", scope.start().toString());
        range.put("end", scope.end().toString());
        range.put("projectId", scope.projectId());
        result.put("range", range);

        Map<String, Object> collection = collection(monthScope);
        Map<String, Object> orders = orders(scope);
        Map<String, Object> rating = rating(scope);
        Map<String, Object> arrears = arrears(monthScope);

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

    private Map<String, Object> collection(AggregationQueryService.MonthScope scope) {
        Map<String, Long> receivable = aggregation.dashboardReceivableByMonth(scope);
        Map<String, Long> paid = aggregation.dashboardPaidByMonth(scope);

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

    private Map<String, Object> arrears(AggregationQueryService.MonthScope scope) {
        Map<String, Object> summary = aggregation.arrearsSummary(scope);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("totalFen", summary.get("totalFen"));
        out.put("houses", summary.get("houses"));

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> byStatus = (List<Map<String, Object>>) summary.get("byStatus");
        List<Map<String, Object>> statusOut = new ArrayList<>();
        for (Map<String, Object> r : byStatus) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("name", "OVERDUE".equals(r.get("name")) ? "逾期" : "待缴");
            item.put("value", ((Number) r.get("value")).longValue());
            statusOut.add(item);
        }
        out.put("byStatus", statusOut);
        out.put("byProject", summary.get("byProject"));
        return out;
    }

    // ---------------- 3. 工单 ----------------

    private Map<String, Object> orders(AggregationQueryService.DateScope scope) {
        List<Map<String, Object>> rows = aggregation.orderMonthlyRows(scope);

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

    private Map<String, Object> rating(AggregationQueryService.DateScope scope) {
        Map<String, Object> totalRow = aggregation.ratingTotals(scope);
        List<Map<String, Object>> distRows = aggregation.ratingDistributionRows(scope);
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

        List<Map<String, Object>> monthly = aggregation.ratingMonthlyRows(scope);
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


    private List<String> mergeMonths(java.util.Set<String> a, java.util.Set<String> b) {
        java.util.TreeSet<String> all = new java.util.TreeSet<>(a);
        all.addAll(b);
        return new ArrayList<>(all);
    }
}
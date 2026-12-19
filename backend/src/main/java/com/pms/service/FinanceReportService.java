package com.pms.service;

import com.pms.common.BizException;
import com.pms.common.ErrorCode;
import com.pms.common.ExcelExportUtil;
import com.pms.security.DataScopeService;
import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 财务报表（只读聚合）：
 * <ul>
 *   <li>应收 = SUM(bill.amount_fen)（排除 VOID）；</li>
 *   <li>实收 = SUM(payment.amount_fen)（status SUCCESS/COMPLETED），按 payment 所属账单账期归集；</li>
 *   <li>欠费 = 应收 − 实收；</li>
 *   <li>缴费方式分布 = 实收按 channel 分组；</li>
 *   <li>退款 = status=REFUNDED 的 payment 汇总（按退款发生月份/渠道/场景）。</li>
 * </ul>
 * 均按小区（DataScopeService）隔离，聚合 SQL 带索引提示。
 */
@Service
public class FinanceReportService {

    private static final String[] CHANNELS = {"CASH", "WECHAT", "ALIPAY", "BANK"};
    private static final Map<String, String> CHANNEL_NAMES = Map.of(
            "CASH", "现金", "WECHAT", "微信", "ALIPAY", "支付宝", "BANK", "转账");

    private final JdbcTemplate jdbc;
    private final DataScopeService dataScopeService;

    public FinanceReportService(JdbcTemplate jdbc, DataScopeService dataScopeService) {
        this.jdbc = jdbc;
        this.dataScopeService = dataScopeService;
    }

    /** 应收（按账期 × 小区 × 收费项目），索引提示走账期复合索引。 */
    private static final String RECEIVABLE_SQL =
            "select b.`period` as m, h.project_id as pid, pj.name as pname, b.fee_item_id as fid, "
                    + "f.name as fname, sum(b.amount_fen) as amt "
                    + "from bill b USE INDEX (idx_bill_period_project) "
                    + "join house h on h.id = b.house_id "
                    + "left join project pj on pj.id = h.project_id "
                    + "left join fee_item f on f.id = b.fee_item_id "
                    + "where b.`period` between ? and ? and (? is null or h.project_id = ?) and b.status <> 'VOID' "
                    + "group by b.`period`, h.project_id, pj.name, b.fee_item_id, f.name";

    /** 实收（按缴费所属账期 × 小区 × 收费项目）。 */
    private static final String RECEIVED_SQL =
            "select b.`period` as m, h.project_id as pid, pj.name as pname, b.fee_item_id as fid, "
                    + "f.name as fname, sum(p.amount_fen) as amt "
                    + "from payment p USE INDEX (idx_payment_bill) "
                    + "join bill b on b.id = p.bill_id join house h on h.id = b.house_id "
                    + "left join project pj on pj.id = h.project_id "
                    + "left join fee_item f on f.id = b.fee_item_id "
                    + "where p.status in ('SUCCESS','COMPLETED') and b.`period` between ? and ? "
                    + "and (? is null or h.project_id = ?) "
                    + "group by b.`period`, h.project_id, pj.name, b.fee_item_id, f.name";

    /** 缴费方式分布（在账期范围内的成功支付，按 channel 分组）。 */
    private static final String CHANNEL_SQL =
            "select p.channel as channel, count(*) as cnt, sum(p.amount_fen) as amt "
                    + "from payment p USE INDEX (idx_payment_bill) "
                    + "join bill b on b.id = p.bill_id join house h on h.id = b.house_id "
                    + "where p.status in ('SUCCESS','COMPLETED') and b.`period` between ? and ? "
                    + "and (? is null or h.project_id = ?) "
                    + "group by p.channel";

    /** 退款汇总（按退款发生月份 × 渠道 × 场景）。 */
    private static final String REFUND_SQL =
            "select date_format(p.created_at, '%Y-%m') as m, p.channel as channel, "
                    + "case when p.remark like '%装修押金%' then '装修押金' "
                    + "     when p.remark like '%余额退款%' or p.remark like '%余额退还%' then '余额退款' "
                    + "     when p.remark like '%押金%' then '押金' else '其他' end as scene, "
                    + "count(*) as cnt, sum(p.amount_fen) as amt "
                    + "from payment p USE INDEX (idx_payment_status_created) "
                    + "left join bill b on b.id = p.bill_id left join house h on h.id = b.house_id "
                    + "where p.status = 'REFUNDED' and date_format(p.created_at, '%Y-%m') between ? and ? "
                    + "and (? is null or h.project_id = ?) "
                    + "group by m, p.channel, scene";

    @Transactional(readOnly = true)
    public Map<String, Object> overview(Long projectId, String startMonth, String endMonth) {
        YearMonth end = parseMonth(endMonth, YearMonth.now());
        YearMonth start = parseMonth(startMonth, end.minusMonths(11));
        if (start.isAfter(end)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "开始月份不能晚于结束月份");
        }
        String sm = start.toString();
        String em = end.toString();
        Long pid = dataScopeService.resolveProjectFilter(projectId);

        Map<String, Agg> details = new LinkedHashMap<>();
        for (Map<String, Object> r : jdbc.queryForList(RECEIVABLE_SQL, sm, em, pid, pid)) {
            Agg a = details.computeIfAbsent(key(r), k -> new Agg(r));
            a.receivable = ((Number) r.get("amt")).longValue();
        }
        for (Map<String, Object> r : jdbc.queryForList(RECEIVED_SQL, sm, em, pid, pid)) {
            Agg a = details.computeIfAbsent(key(r), k -> new Agg(r));
            a.received = ((Number) r.get("amt")).longValue();
        }

        // 按月份（补齐零值）
        Map<String, long[]> monthly = new LinkedHashMap<>();
        List<String> months = new ArrayList<>();
        for (YearMonth ym = start; !ym.isAfter(end); ym = ym.plusMonths(1)) {
            months.add(ym.toString());
            monthly.put(ym.toString(), new long[2]);
        }
        Map<Long, long[]> byProject = new LinkedHashMap<>();
        Map<Long, String> projectNames = new LinkedHashMap<>();
        Map<Long, long[]> byFeeItem = new LinkedHashMap<>();
        Map<Long, String> feeNames = new LinkedHashMap<>();
        Map<String, long[]> monthProject = new LinkedHashMap<>();
        Map<String, String[]> monthProjectNames = new LinkedHashMap<>();
        Map<String, long[]> monthFee = new LinkedHashMap<>();
        Map<String, String[]> monthFeeNames = new LinkedHashMap<>();

        for (Agg a : details.values()) {
            long[] m = monthly.computeIfAbsent(a.month, k -> new long[2]);
            m[0] += a.receivable;
            m[1] += a.received;
            byProject.computeIfAbsent(a.projectId, k -> new long[2]);
            byProject.get(a.projectId)[0] += a.receivable;
            byProject.get(a.projectId)[1] += a.received;
            projectNames.putIfAbsent(a.projectId, a.projectName);
            byFeeItem.computeIfAbsent(a.feeItemId, k -> new long[2]);
            byFeeItem.get(a.feeItemId)[0] += a.receivable;
            byFeeItem.get(a.feeItemId)[1] += a.received;
            feeNames.putIfAbsent(a.feeItemId, a.feeName);
            String mpKey = a.month + "|" + a.projectId;
            monthProject.computeIfAbsent(mpKey, k -> new long[2]);
            monthProject.get(mpKey)[0] += a.receivable;
            monthProject.get(mpKey)[1] += a.received;
            monthProjectNames.putIfAbsent(mpKey, new String[]{a.month, a.projectName});
            String mfKey = a.month + "|" + a.feeItemId;
            monthFee.computeIfAbsent(mfKey, k -> new long[2]);
            monthFee.get(mfKey)[0] += a.receivable;
            monthFee.get(mfKey)[1] += a.received;
            monthFeeNames.putIfAbsent(mfKey, new String[]{a.month, a.feeName});
        }

        long totalRec = 0;
        long totalPay = 0;
        List<Map<String, Object>> monthlyList = new ArrayList<>();
        for (String month : months) {
            long[] v = monthly.get(month);
            totalRec += v[0];
            totalPay += v[1];
            monthlyList.add(monthRow(month, v[0], v[1]));
        }
        List<Map<String, Object>> byProjectList = new ArrayList<>();
        for (Map.Entry<Long, long[]> e : byProject.entrySet()) {
            long[] v = e.getValue();
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("projectId", e.getKey());
            row.put("projectName", projectNames.getOrDefault(e.getKey(), "未分配小区"));
            row.put("receivableFen", v[0]);
            row.put("receivedFen", v[1]);
            row.put("arrearsFen", v[0] - v[1]);
            byProjectList.add(row);
        }
        List<Map<String, Object>> byFeeItemList = new ArrayList<>();
        for (Map.Entry<Long, long[]> e : byFeeItem.entrySet()) {
            long[] v = e.getValue();
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("feeItemId", e.getKey());
            row.put("feeName", feeNames.getOrDefault(e.getKey(), "未知费用项"));
            row.put("receivableFen", v[0]);
            row.put("receivedFen", v[1]);
            row.put("arrearsFen", v[0] - v[1]);
            byFeeItemList.add(row);
        }
        List<Map<String, Object>> monthlyByProject = new ArrayList<>();
        for (Map.Entry<String, long[]> e : monthProject.entrySet()) {
            String[] meta = monthProjectNames.get(e.getKey());
            long[] v = e.getValue();
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("month", meta[0]);
            row.put("projectName", meta[1]);
            row.put("receivableFen", v[0]);
            row.put("receivedFen", v[1]);
            row.put("arrearsFen", v[0] - v[1]);
            monthlyByProject.add(row);
        }
        List<Map<String, Object>> monthlyByFeeItem = new ArrayList<>();
        for (Map.Entry<String, long[]> e : monthFee.entrySet()) {
            String[] meta = monthFeeNames.get(e.getKey());
            long[] v = e.getValue();
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("month", meta[0]);
            row.put("feeName", meta[1]);
            row.put("receivableFen", v[0]);
            row.put("receivedFen", v[1]);
            row.put("arrearsFen", v[0] - v[1]);
            monthlyByFeeItem.add(row);
        }

        // 缴费方式分布
        Map<String, long[]> channels = new LinkedHashMap<>();
        for (String c : CHANNELS) {
            channels.put(c, new long[2]);
        }
        for (Map<String, Object> r : jdbc.queryForList(CHANNEL_SQL, sm, em, pid, pid)) {
            String c = String.valueOf(r.get("channel"));
            long[] v = channels.computeIfAbsent(c, k -> new long[2]);
            v[0] += ((Number) r.get("cnt")).longValue();
            v[1] += ((Number) r.get("amt")).longValue();
        }
        List<Map<String, Object>> channelList = new ArrayList<>();
        for (Map.Entry<String, long[]> e : channels.entrySet()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("channel", e.getKey());
            row.put("name", CHANNEL_NAMES.getOrDefault(e.getKey(), e.getKey()));
            row.put("count", e.getValue()[0]);
            row.put("amountFen", e.getValue()[1]);
            channelList.add(row);
        }

        // 退款汇总
        long refundTotal = 0;
        long refundCount = 0;
        TreeMap<String, long[]> refundMonth = new TreeMap<>();
        Map<String, long[]> refundChannel = new LinkedHashMap<>();
        for (String c : CHANNELS) {
            refundChannel.put(c, new long[2]);
        }
        Map<String, long[]> refundScene = new LinkedHashMap<>();
        for (Map<String, Object> r : jdbc.queryForList(REFUND_SQL, sm, em, pid, pid)) {
            String m = String.valueOf(r.get("m"));
            String c = String.valueOf(r.get("channel"));
            String scene = String.valueOf(r.get("scene"));
            long cnt = ((Number) r.get("cnt")).longValue();
            long amt = ((Number) r.get("amt")).longValue();
            refundCount += cnt;
            refundTotal += amt;
            long[] mv = refundMonth.computeIfAbsent(m, k -> new long[2]);
            mv[0] += cnt;
            mv[1] += amt;
            long[] cv = refundChannel.computeIfAbsent(c, k -> new long[2]);
            cv[0] += cnt;
            cv[1] += amt;
            long[] sv = refundScene.computeIfAbsent(scene, k -> new long[2]);
            sv[0] += cnt;
            sv[1] += amt;
        }
        List<Map<String, Object>> refundByMonth = new ArrayList<>();
        for (Map.Entry<String, long[]> e : refundMonth.entrySet()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("month", e.getKey());
            row.put("count", e.getValue()[0]);
            row.put("amountFen", e.getValue()[1]);
            refundByMonth.add(row);
        }
        List<Map<String, Object>> refundByChannel = new ArrayList<>();
        for (Map.Entry<String, long[]> e : refundChannel.entrySet()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("channel", e.getKey());
            row.put("name", CHANNEL_NAMES.getOrDefault(e.getKey(), e.getKey()));
            row.put("count", e.getValue()[0]);
            row.put("amountFen", e.getValue()[1]);
            refundByChannel.add(row);
        }
        List<Map<String, Object>> refundByScene = new ArrayList<>();
        for (Map.Entry<String, long[]> e : refundScene.entrySet()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("scene", e.getKey());
            row.put("count", e.getValue()[0]);
            row.put("amountFen", e.getValue()[1]);
            refundByScene.add(row);
        }
        Map<String, Object> refund = new LinkedHashMap<>();
        refund.put("count", refundCount);
        refund.put("totalFen", refundTotal);
        refund.put("byMonth", refundByMonth);
        refund.put("byChannel", refundByChannel);
        refund.put("byScene", refundByScene);

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("receivableFen", totalRec);
        summary.put("receivedFen", totalPay);
        summary.put("arrearsFen", totalRec - totalPay);
        summary.put("refundFen", refundTotal);
        summary.put("refundCount", refundCount);
        summary.put("collectionRate", rate(totalPay, totalRec));

        Map<String, Object> range = new LinkedHashMap<>();
        range.put("startMonth", sm);
        range.put("endMonth", em);
        range.put("projectId", pid);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("range", range);
        out.put("summary", summary);
        out.put("monthly", monthlyList);
        out.put("byProject", byProjectList);
        out.put("byFeeItem", byFeeItemList);
        out.put("monthlyByProject", monthlyByProject);
        out.put("monthlyByFeeItem", monthlyByFeeItem);
        out.put("channelDistribution", channelList);
        out.put("refund", refund);
        return out;
    }

    // ---------------- 导出（多工作表） ----------------

    @Transactional(readOnly = true)
    public List<ExcelExportUtil.SheetData> exportSheets(Long projectId, String startMonth, String endMonth) {
        Map<String, Object> data = overview(projectId, startMonth, endMonth);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> monthly = (List<Map<String, Object>>) data.get("monthly");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> byProject = (List<Map<String, Object>>) data.get("byProject");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> byFeeItem = (List<Map<String, Object>>) data.get("byFeeItem");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> channels = (List<Map<String, Object>>) data.get("channelDistribution");
        @SuppressWarnings("unchecked")
        Map<String, Object> refund = (Map<String, Object>) data.get("refund");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> refundByMonth = (List<Map<String, Object>>) refund.get("byMonth");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> refundByScene = (List<Map<String, Object>>) refund.get("byScene");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> refundByChannel = (List<Map<String, Object>>) refund.get("byChannel");

        List<ExcelExportUtil.SheetData> sheets = new ArrayList<>();
        List<String[]> monthRows = new ArrayList<>();
        for (Map<String, Object> m : monthly) {
            monthRows.add(row(str(m.get("month")), money((Number) m.get("receivableFen")),
                    money((Number) m.get("receivedFen")), money((Number) m.get("arrearsFen")),
                    rateStr((Number) m.get("receivedFen"), (Number) m.get("receivableFen"))));
        }
        sheets.add(new ExcelExportUtil.SheetData("月度汇总",
                new String[]{"账期", "应收(元)", "实收(元)", "欠费(元)", "收费率(%)"}, monthRows));

        List<String[]> projRows = new ArrayList<>();
        for (Map<String, Object> p : byProject) {
            projRows.add(row(str(p.get("projectName")), money((Number) p.get("receivableFen")),
                    money((Number) p.get("receivedFen")), money((Number) p.get("arrearsFen"))));
        }
        sheets.add(new ExcelExportUtil.SheetData("按小区",
                new String[]{"小区", "应收(元)", "实收(元)", "欠费(元)"}, projRows));

        List<String[]> feeRows = new ArrayList<>();
        for (Map<String, Object> f : byFeeItem) {
            feeRows.add(row(str(f.get("feeName")), money((Number) f.get("receivableFen")),
                    money((Number) f.get("receivedFen")), money((Number) f.get("arrearsFen"))));
        }
        sheets.add(new ExcelExportUtil.SheetData("按收费项目",
                new String[]{"收费项目", "应收(元)", "实收(元)", "欠费(元)"}, feeRows));

        List<String[]> channelRows = new ArrayList<>();
        for (Map<String, Object> c : channels) {
            channelRows.add(row(str(c.get("name")), String.valueOf(c.get("count")),
                    money((Number) c.get("amountFen"))));
        }
        sheets.add(new ExcelExportUtil.SheetData("缴费方式分布",
                new String[]{"缴费方式", "笔数", "金额(元)"}, channelRows));

        List<String[]> refundMonthRows = new ArrayList<>();
        for (Map<String, Object> r : refundByMonth) {
            refundMonthRows.add(row(str(r.get("month")), String.valueOf(r.get("count")),
                    money((Number) r.get("amountFen"))));
        }
        sheets.add(new ExcelExportUtil.SheetData("退款汇总",
                new String[]{"月份", "退款笔数", "退款金额(元)"}, refundMonthRows));

        List<String[]> refundSceneRows = new ArrayList<>();
        for (Map<String, Object> r : refundByScene) {
            refundSceneRows.add(row(str(r.get("scene")), String.valueOf(r.get("count")),
                    money((Number) r.get("amountFen"))));
        }
        sheets.add(new ExcelExportUtil.SheetData("退款场景",
                new String[]{"场景", "退款笔数", "退款金额(元)"}, refundSceneRows));

        List<String[]> refundChannelRows = new ArrayList<>();
        for (Map<String, Object> r : refundByChannel) {
            refundChannelRows.add(row(str(r.get("name")), String.valueOf(r.get("count")),
                    money((Number) r.get("amountFen"))));
        }
        sheets.add(new ExcelExportUtil.SheetData("退款渠道",
                new String[]{"渠道", "退款笔数", "退款金额(元)"}, refundChannelRows));
        return sheets;
    }

    // ---------------- 工具 ----------------

    private YearMonth parseMonth(String text, YearMonth def) {
        if (text == null || text.isBlank()) {
            return def;
        }
        String t = text.trim();
        if (!t.matches("\\d{4}-(0[1-9]|1[0-2])")) {
            throw new BizException(ErrorCode.PARAM_INVALID, "月份格式应为 YYYY-MM：" + text);
        }
        return YearMonth.parse(t);
    }

    private String key(Map<String, Object> r) {
        return r.get("m") + "|" + r.get("pid") + "|" + r.get("fid");
    }

    private Map<String, Object> monthRow(String month, long rec, long pay) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("month", month);
        row.put("receivableFen", rec);
        row.put("receivedFen", pay);
        row.put("arrearsFen", rec - pay);
        row.put("collectionRate", rate(pay, rec));
        return row;
    }

    private double rate(Number received, Number receivable) {
        long r = receivable == null ? 0 : receivable.longValue();
        long p = received == null ? 0 : received.longValue();
        return r <= 0 ? 0d : Math.round(p * 10000.0 / r) / 100.0;
    }

    private String rateStr(Number received, Number receivable) {
        return String.format("%.2f", rate(received, receivable));
    }

    private String money(Number fen) {
        long v = fen == null ? 0L : fen.longValue();
        return BigDecimal.valueOf(v, 2).toPlainString();
    }

    private String str(Object o) {
        return o == null ? "" : String.valueOf(o);
    }

    private String[] row(String... cells) {
        return cells;
    }

    private static final class Agg {
        final String month;
        final Long projectId;
        final String projectName;
        final Long feeItemId;
        final String feeName;
        long receivable;
        long received;

        Agg(Map<String, Object> r) {
            this.month = String.valueOf(r.get("m"));
            this.projectId = r.get("pid") == null ? null : ((Number) r.get("pid")).longValue();
            this.projectName = r.get("pname") == null ? "未分配小区" : String.valueOf(r.get("pname"));
            this.feeItemId = r.get("fid") == null ? null : ((Number) r.get("fid")).longValue();
            this.feeName = r.get("fname") == null ? "未知费用项" : String.valueOf(r.get("fname"));
        }
    }
}

package com.pms.service;

import com.pms.common.BizException;
import com.pms.common.ErrorCode;
import com.pms.security.DataScopeService;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 导出查询：按批返回字符串行（与列表接口同口径的筛选 + 小区数据范围）。 */
@Service
public class ExportService {

    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final JdbcTemplate jdbc;
    private final DataScopeService dataScopeService;

    public ExportService(JdbcTemplate jdbc, DataScopeService dataScopeService) {
        this.jdbc = jdbc;
        this.dataScopeService = dataScopeService;
    }

    // ---------------- 账单明细 ----------------

    public List<String[]> billRows(String period, String status, Long houseId, int offset, int limit) {
        StringBuilder sql = new StringBuilder(
                "select b.id, h.building_no, h.unit_no, h.room_no, f.name as fee_name, b.`period`, "
                        + "b.amount_fen, b.paid_fen, b.due_date, b.status "
                        + "from bill b join house h on h.id = b.house_id left join fee_item f on f.id = b.fee_item_id where 1=1");
        List<Object> args = new ArrayList<>();
        Long scope = dataScopeService.currentProjectScope();
        if (scope != null) {
            sql.append(" and h.project_id = ?");
            args.add(scope);
        }
        if (period != null && !period.isBlank()) {
            sql.append(" and b.`period` = ?");
            args.add(period.trim());
        }
        if (status != null && !status.isBlank()) {
            sql.append(" and b.status = ?");
            args.add(status.trim().toUpperCase());
        }
        if (houseId != null) {
            sql.append(" and b.house_id = ?");
            args.add(houseId);
        }
        sql.append(" order by b.id desc limit ? offset ?");
        args.add(limit);
        args.add(offset);
        return jdbc.query(sql.toString(), (rs, i) -> new String[]{
                String.valueOf(rs.getLong("id")),
                house(rs.getString("building_no"), rs.getString("unit_no"), rs.getString("room_no")),
                nvl(rs.getString("fee_name")),
                nvl(rs.getString("period")),
                money(rs.getLong("amount_fen")),
                money(rs.getLong("paid_fen")),
                date(rs.getTimestamp("due_date")),
                nvl(rs.getString("status"))
        }, args.toArray());
    }

    // ---------------- 缴费流水 ----------------

    public List<String[]> paymentRows(String status, String period, Long houseId, int offset, int limit) {
        StringBuilder sql = new StringBuilder(
                "select p.id, p.bill_id, h.building_no, h.unit_no, h.room_no, u.real_name as payer_name, u.phone, "
                        + "p.channel, p.trade_no, p.amount_fen, p.status, p.paid_at, p.created_at "
                        + "from payment p left join bill b on b.id = p.bill_id left join house h on h.id = b.house_id "
                        + "left join sys_user u on u.id = p.payer_id where 1=1");
        List<Object> args = new ArrayList<>();
        Long scope = dataScopeService.currentProjectScope();
        if (scope != null) {
            sql.append(" and h.project_id = ?");
            args.add(scope);
        }
        if (status != null && !status.isBlank()) {
            sql.append(" and p.status = ?");
            args.add(status.trim().toUpperCase());
        }
        if (period != null && !period.isBlank()) {
            sql.append(" and b.`period` = ?");
            args.add(period.trim());
        }
        if (houseId != null) {
            sql.append(" and b.house_id = ?");
            args.add(houseId);
        }
        sql.append(" order by p.id desc limit ? offset ?");
        args.add(limit);
        args.add(offset);
        return jdbc.query(sql.toString(), (rs, i) -> new String[]{
                String.valueOf(rs.getLong("id")),
                String.valueOf(rs.getLong("bill_id")),
                house(rs.getString("building_no"), rs.getString("unit_no"), rs.getString("room_no")),
                nvl(rs.getString("payer_name")),
                nvl(rs.getString("phone")),
                nvl(rs.getString("channel")),
                nvl(rs.getString("trade_no")),
                money(rs.getLong("amount_fen")),
                nvl(rs.getString("status")),
                ts(rs.getTimestamp("paid_at")),
                ts(rs.getTimestamp("created_at"))
        }, args.toArray());
    }

    // ---------------- 工单列表 ----------------

    public List<String[]> repairOrderRows(String status, String category, String keyword, int offset, int limit) {
        StringBuilder sql = new StringBuilder(
                "select o.id, h.building_no, h.unit_no, h.room_no, o.category, o.description, o.urgency, o.status, "
                        + "c.real_name as creator_name, a.real_name as assignee_name, o.created_at, o.completed_at "
                        + "from repair_order o join house h on h.id = o.house_id "
                        + "left join sys_user c on c.id = o.creator_id left join sys_user a on a.id = o.assignee_id where 1=1");
        List<Object> args = new ArrayList<>();
        Long scope = dataScopeService.currentProjectScope();
        if (scope != null) {
            sql.append(" and h.project_id = ?");
            args.add(scope);
        }
        if (status != null && !status.isBlank()) {
            sql.append(" and o.status = ?");
            args.add(status.trim().toUpperCase());
        }
        if (category != null && !category.isBlank()) {
            sql.append(" and o.category = ?");
            args.add(category.trim().toUpperCase());
        }
        if (keyword != null && !keyword.isBlank()) {
            sql.append(" and o.description like ?");
            args.add("%" + keyword.trim() + "%");
        }
        sql.append(" order by o.id desc limit ? offset ?");
        args.add(limit);
        args.add(offset);
        return jdbc.query(sql.toString(), (rs, i) -> new String[]{
                String.valueOf(rs.getLong("id")),
                house(rs.getString("building_no"), rs.getString("unit_no"), rs.getString("room_no")),
                nvl(rs.getString("category")),
                nvl(rs.getString("description")),
                nvl(rs.getString("urgency")),
                nvl(rs.getString("status")),
                nvl(rs.getString("creator_name")),
                nvl(rs.getString("assignee_name")),
                ts(rs.getTimestamp("created_at")),
                ts(rs.getTimestamp("completed_at"))
        }, args.toArray());
    }

    // ---------------- 业主/用户列表 ----------------

    public List<String[]> userRows(String keyword, String userType, String status, int offset, int limit) {
        StringBuilder sql = new StringBuilder(
                "select u.id, u.phone, u.real_name, u.user_type, u.staff_role, u.status, u.created_at "
                        + "from sys_user u where 1=1");
        List<Object> args = new ArrayList<>();
        Long scope = dataScopeService.currentProjectScope();
        if (scope != null) {
            sql.append(" and u.project_id = ?");
            args.add(scope);
        }
        if (userType != null && !userType.isBlank()) {
            sql.append(" and u.user_type = ?");
            args.add(userType.trim().toUpperCase());
        }
        if (status != null && !status.isBlank()) {
            sql.append(" and u.status = ?");
            args.add(status.trim().toUpperCase());
        }
        if (keyword != null && !keyword.isBlank()) {
            sql.append(" and (u.phone like ? or u.real_name like ?)");
            String kw = "%" + keyword.trim() + "%";
            args.add(kw);
            args.add(kw);
        }
        sql.append(" order by u.id desc limit ? offset ?");
        args.add(limit);
        args.add(offset);
        return jdbc.query(sql.toString(), (rs, i) -> new String[]{
                String.valueOf(rs.getLong("id")),
                nvl(rs.getString("phone")),
                nvl(rs.getString("real_name")),
                nvl(rs.getString("user_type")),
                nvl(rs.getString("staff_role")),
                nvl(rs.getString("status")),
                ts(rs.getTimestamp("created_at"))
        }, args.toArray());
    }

    // ---------------- 审计日志 ----------------

    public Map<String, Object> auditLogPage(String action, String keyword, Long actorId,
                                            String startDate, String endDate, int page, int pageSize) {
        StringBuilder where = new StringBuilder(" where 1=1");
        List<Object> args = auditWhere(where, action, keyword, actorId, startDate, endDate);
        Long total = jdbc.queryForObject("select count(*) from audit_logs a" + where, Long.class, args.toArray());
        int p = Math.max(page, 1);
        int size = Math.min(Math.max(pageSize, 1), 100);
        List<Object> pageArgs = new ArrayList<>(args);
        pageArgs.add(size);
        pageArgs.add((p - 1) * size);
        List<Map<String, Object>> list = jdbc.queryForList(
                "select a.id, a.actor_id, u.real_name as actor_name, a.action, a.target, "
                        + "a.detail_json, a.created_at from audit_logs a left join sys_user u on u.id = a.actor_id"
                        + where + " order by a.id desc limit ? offset ?", pageArgs.toArray());
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("list", list);
        out.put("total", total == null ? 0 : total);
        return out;
    }

    public List<String[]> auditLogRows(String action, String keyword, Long actorId,
                                       String startDate, String endDate, int offset, int limit) {
        StringBuilder where = new StringBuilder(" where 1=1");
        List<Object> args = auditWhere(where, action, keyword, actorId, startDate, endDate);
        args.add(limit);
        args.add(offset);
        return jdbc.query(
                "select a.id, a.actor_id, u.real_name as actor_name, a.action, a.target, "
                        + "a.detail_json, a.created_at from audit_logs a left join sys_user u on u.id = a.actor_id"
                        + where + " order by a.id desc limit ? offset ?",
                (rs, i) -> new String[]{
                        String.valueOf(rs.getLong("id")),
                        String.valueOf(rs.getLong("actor_id")),
                        nvl(rs.getString("actor_name")),
                        nvl(rs.getString("action")),
                        nvl(rs.getString("target")),
                        nvl(rs.getString("detail_json")),
                        ts(rs.getTimestamp("created_at"))
                }, args.toArray());
    }

    private List<Object> auditWhere(StringBuilder where, String action, String keyword, Long actorId,
                                    String startDate, String endDate) {
        List<Object> args = new ArrayList<>();
        if (action != null && !action.isBlank()) {
            where.append(" and a.action = ?");
            args.add(action.trim());
        }
        if (actorId != null) {
            where.append(" and a.actor_id = ?");
            args.add(actorId);
        }
        if (keyword != null && !keyword.isBlank()) {
            where.append(" and (a.action like ? or a.target like ? or cast(a.detail_json as char) like ?)");
            String kw = "%" + keyword.trim() + "%";
            args.add(kw);
            args.add(kw);
            args.add(kw);
        }
        if (startDate != null && !startDate.isBlank()) {
            where.append(" and a.created_at >= ?");
            args.add(parseDate(startDate) + " 00:00:00");
        }
        if (endDate != null && !endDate.isBlank()) {
            where.append(" and a.created_at <= ?");
            args.add(parseDate(endDate) + " 23:59:59");
        }
        return args;
    }

    // ---------------- 工具 ----------------

    private String parseDate(String text) {
        try {
            return LocalDate.parse(text.trim()).toString();
        } catch (Exception e) {
            throw new BizException(ErrorCode.PARAM_INVALID, "日期格式应为 yyyy-MM-dd：" + text);
        }
    }

    private String house(String buildingNo, String unitNo, String roomNo) {
        return nvl(buildingNo) + " " + nvl(unitNo) + " 单元 " + nvl(roomNo);
    }

    private String money(long fen) {
        return BigDecimal.valueOf(fen, 2).toPlainString();
    }

    private String date(Timestamp ts) {
        return ts == null ? "" : ts.toLocalDateTime().toLocalDate().toString();
    }

    private String ts(Timestamp ts) {
        return ts == null ? "" : ts.toLocalDateTime().format(DT);
    }

    private String nvl(String s) {
        return s == null ? "" : s;
    }
}

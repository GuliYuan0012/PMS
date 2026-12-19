package com.pms.service;

import com.pms.common.BizException;
import com.pms.common.ErrorCode;
import com.pms.security.DataScopeService;
import com.pms.security.OwnershipChecker;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 装修备案：提交、审核、巡查、验收、违规（关联 incident）、押金收取与退还（复用账单/支付流水）。 */
@Service
public class RenovationService {

    private static final Set<String> STATUSES = Set.of("REGISTERED", "CONSTRUCTION", "ACCEPTED", "VIOLATION", "REJECTED");

    private final JdbcTemplate jdbc;
    private final FlowEngine flowEngine;
    private final DataScopeService dataScopeService;
    private final OwnershipChecker ownershipChecker;
    private final AuditLogService auditLogService;
    private final BillAdminService billAdminService;

    public RenovationService(JdbcTemplate jdbc, DataScopeService dataScopeService, OwnershipChecker ownershipChecker,
                             AuditLogService auditLogService, BillAdminService billAdminService, FlowEngine flowEngine) {
        this.jdbc = jdbc;
        this.flowEngine = flowEngine;
        this.dataScopeService = dataScopeService;
        this.ownershipChecker = ownershipChecker;
        this.auditLogService = auditLogService;
        this.billAdminService = billAdminService;
    }

    private static final String BASE =
            "select r.id, r.project_id, p.name as project_name, r.house_id, h.building_no, h.unit_no, h.room_no, "
                    + "h.status as house_status, r.owner_name, r.company_name, r.start_date, r.end_date, r.deposit_fen, "
                    + "r.status, r.acceptance_note, r.accepted_at, r.incident_id, r.deposit_bill_id, "
                    + "r.refund_payment_id, r.refunded_at, r.remark, r.created_at, r.updated_at "
                    + "from renovation_record r join house h on h.id = r.house_id "
                    + "left join project p on p.id = r.project_id where 1=1";

    // ---------------- 查询 ----------------

    @Transactional(readOnly = true)
    public Map<String, Object> page(Long projectId, Long houseId, String status, String keyword,
                                    int page, int pageSize) {
        StringBuilder sql = new StringBuilder(BASE);
        List<Object> args = new ArrayList<>();
        Long scope = dataScopeService.currentProjectScope();
        if (scope != null) {
            sql.append(" and r.project_id = ?");
            args.add(scope);
        } else if (projectId != null) {
            sql.append(" and r.project_id = ?");
            args.add(projectId);
        }
        if (houseId != null) {
            sql.append(" and r.house_id = ?");
            args.add(houseId);
        }
        if (status != null && !status.isBlank()) {
            sql.append(" and r.status = ?");
            args.add(status.trim().toUpperCase());
        }
        if (keyword != null && !keyword.isBlank()) {
            sql.append(" and (r.owner_name like ? or r.company_name like ? or h.building_no like ? or h.room_no like ?)");
            String kw = "%" + keyword.trim() + "%";
            args.add(kw);
            args.add(kw);
            args.add(kw);
            args.add(kw);
        }
        sql.append(" order by r.id desc");
        return paged(jdbc.queryForList(sql.toString(), args.toArray()), page, pageSize);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> detail(Long id) {
        List<Map<String, Object>> rows = jdbc.queryForList(BASE + " and r.id = ?", id);
        if (rows.isEmpty()) {
            throw new BizException(ErrorCode.NOT_FOUND, "装修备案不存在");
        }
        Map<String, Object> row = rows.get(0);
        checkScope(((Number) row.get("project_id")).longValue());
        return row;
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> patrols(Long id) {
        detail(id);
        return jdbc.queryForList(
                "select p.id, p.renovation_id, p.inspector_id, u.real_name as inspector_name, p.content, p.created_at "
                        + "from renovation_patrol p left join sys_user u on u.id = p.inspector_id "
                        + "where p.renovation_id = ? order by p.id desc", id);
    }

    // ---------------- 备案 ----------------

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> create(Long houseId, String ownerName, String companyName,
                                      LocalDate startDate, LocalDate endDate, Long depositFen) {
        if (houseId == null || startDate == null || endDate == null) {
            throw new BizException(ErrorCode.PARAM_REQUIRED, "房屋与开完工日期不能为空");
        }
        String owner = require(ownerName, "业主不能为空");
        if (endDate.isBefore(startDate)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "完工日期不能早于开工日期");
        }
        long deposit = depositFen == null ? 0L : depositFen;
        if (deposit < 0) {
            throw new BizException(ErrorCode.PARAM_INVALID, "押金不能为负数");
        }
        Long projectId = resolveHouse(houseId);
        checkScope(projectId);
        Integer active = jdbc.queryForObject(
                "select count(*) from renovation_record where house_id = ? and status in ('REGISTERED','CONSTRUCTION')",
                Integer.class, houseId);
        if (active != null && active > 0) {
            throw new BizException(ErrorCode.DUPLICATE_SUBMIT, "该房屋已有在办（备案/施工中）的装修记录");
        }
        jdbc.update("insert into renovation_record (project_id, house_id, owner_name, company_name, start_date, end_date, "
                        + "deposit_fen, status) values (?, ?, ?, ?, ?, ?, ?, 'REGISTERED')",
                projectId, houseId, owner, blankToNull(companyName), startDate, endDate, deposit);
        Long id = jdbc.queryForObject("select last_insert_id()", Long.class);
        if (deposit > 0) {
            collectDeposit(id, houseId, startDate, deposit);
        }
        flowEngine.transition("RENOVATION", id, "", "REGISTER", "登记装修");
        auditLogService.record(ownershipChecker.currentUserId(), "RENOVATION_CREATE", "renovation_record:" + id,
                "house=" + houseId + ",depositFen=" + deposit);
        return detail(id);
    }

    /** 收取押金：走现有 fee_item + bill 出账，再记一笔 SUCCESS 支付流水。 */
    private void collectDeposit(Long recordId, Long houseId, LocalDate startDate, long depositFen) {
        List<Long> feeItems = jdbc.query("select id from fee_item where name = '装修押金' order by id limit 1",
                (rs, i) -> rs.getLong(1));
        if (feeItems.isEmpty()) {
            throw new BizException(ErrorCode.BUSINESS_RULE, "未配置「装修押金」费用项");
        }
        String period = YearMonth.from(startDate).format(DateTimeFormatter.ofPattern("yyyy-MM"));
        billAdminService.generateForHouse(period, feeItems.get(0), houseId, depositFen);
        List<Map<String, Object>> bills = jdbc.queryForList(
                "select id, status, amount_fen from bill where house_id = ? and fee_item_id = ? and period = ? "
                        + "and status <> 'VOID' order by id desc limit 1", houseId, feeItems.get(0), period);
        if (bills.isEmpty()) {
            throw new BizException(ErrorCode.BUSINESS_RULE, "押金账单生成失败");
        }
        long billId = ((Number) bills.get(0).get("id")).longValue();
        long amount = ((Number) bills.get(0).get("amount_fen")).longValue();
        if (!"PAID".equals(bills.get(0).get("status"))) {
            jdbc.update("update bill set paid_fen = amount_fen, status = 'PAID' where id = ?", billId);
            jdbc.update("insert into payment (bill_id, payer_id, channel, trade_no, amount_fen, status, paid_at, remark) "
                            + "values (?, ?, 'CASH', ?, ?, 'SUCCESS', now(), ?)",
                    billId, ownershipChecker.currentUserId(), "DP" + UUID.randomUUID().toString().replace("-", ""),
                    amount, "装修押金收取 renovation_record:" + recordId);
        }
        jdbc.update("update renovation_record set deposit_bill_id = ? where id = ?", billId, recordId);
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> update(Long id, String ownerName, String companyName,
                                      LocalDate startDate, LocalDate endDate, Long depositFen) {
        Map<String, Object> old = detail(id);
        if (!"REGISTERED".equals(old.get("status"))) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION, "只有备案中的记录可以修改");
        }
        String owner = require(ownerName, "业主不能为空");
        if (startDate == null || endDate == null) {
            throw new BizException(ErrorCode.PARAM_REQUIRED, "开完工日期不能为空");
        }
        if (endDate.isBefore(startDate)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "完工日期不能早于开工日期");
        }
        long deposit = depositFen == null ? 0L : depositFen;
        if (deposit < 0) {
            throw new BizException(ErrorCode.PARAM_INVALID, "押金不能为负数");
        }
        jdbc.update("update renovation_record set owner_name = ?, company_name = ?, start_date = ?, end_date = ?, "
                        + "deposit_fen = ? where id = ?",
                owner, blankToNull(companyName), startDate, endDate, deposit, id);
        auditLogService.record(ownershipChecker.currentUserId(), "RENOVATION_UPDATE", "renovation_record:" + id, owner);
        return detail(id);
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        Map<String, Object> old = detail(id);
        if (!"REGISTERED".equals(old.get("status"))) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION, "只有备案中的记录可以删除");
        }
        jdbc.update("delete from renovation_patrol where renovation_id = ?", id);
        jdbc.update("delete from renovation_record where id = ?", id);
        auditLogService.record(ownershipChecker.currentUserId(), "RENOVATION_DELETE", "renovation_record:" + id, "");
    }

    // ---------------- 审核 ----------------

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> review(Long id, boolean approved, String remark) {
        Map<String, Object> old = detail(id);
        String from = String.valueOf(old.get("status"));
        String to = flowEngine.transition("RENOVATION", id, from, approved ? "APPROVE" : "REJECT", remark);
        if (approved) {
            List<String> houseStatuses = jdbc.query("select status from house where id = ?",
                    (rs, i) -> rs.getString(1), ((Number) old.get("house_id")).longValue());
            String before = houseStatuses.isEmpty() ? "OCCUPIED" : houseStatuses.get(0);
            jdbc.update("update renovation_record set status = ?, house_status_before = ?, "
                    + "remark = coalesce(?, remark) where id = ?", to, before, blankToNull(remark), id);
            jdbc.update("update house set status = 'RENOVATING' where id = ?", ((Number) old.get("house_id")).longValue());
            auditLogService.record(ownershipChecker.currentUserId(), "RENOVATION_APPROVE", "renovation_record:" + id,
                    "houseStatus " + before + " -> RENOVATING");
        } else {
            jdbc.update("update renovation_record set status = ?, remark = ? where id = ?",
                    to, blankToNull(remark), id);
            auditLogService.record(ownershipChecker.currentUserId(), "RENOVATION_REJECT", "renovation_record:" + id,
                    String.valueOf(remark));
        }
        return detail(id);
    }

    // ---------------- 巡查 ----------------

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> patrol(Long id, String content) {
        Map<String, Object> old = detail(id);
        if (!"CONSTRUCTION".equals(old.get("status"))) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION, "只有施工中的装修记录可以添加巡查");
        }
        String c = require(content, "巡查内容不能为空");
        jdbc.update("insert into renovation_patrol (renovation_id, inspector_id, content) values (?, ?, ?)",
                id, ownershipChecker.currentUserId(), c);
        Long pid = jdbc.queryForObject("select last_insert_id()", Long.class);
        auditLogService.record(ownershipChecker.currentUserId(), "RENOVATION_PATROL", "renovation_patrol:" + pid,
                c);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("patrolId", pid);
        out.put("renovationId", id);
        out.put("content", c);
        return out;
    }

    // ---------------- 验收 / 退押金 ----------------

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> accept(Long id, String acceptanceNote) {
        Map<String, Object> old = detail(id);
        String note = require(acceptanceNote, "验收记录不能为空");
        String from = String.valueOf(old.get("status"));
        String to = flowEngine.transition("RENOVATION", id, from, "ACCEPT", note);
        Long houseId = ((Number) old.get("house_id")).longValue();
        jdbc.update("update renovation_record set status = ?, acceptance_note = ?, accepted_at = now() where id = ?",
                to, note, id);
        // 恢复房屋状态：优先恢复备案前状态
        List<String> beforeRows = jdbc.query(
                "select house_status_before from renovation_record where id = ?",
                (rs, i) -> rs.getString(1), id);
        String restore = (beforeRows.isEmpty() || beforeRows.get(0) == null) ? "OCCUPIED" : beforeRows.get(0);
        jdbc.update("update house set status = ? where id = ?", restore, houseId);
        auditLogService.record(ownershipChecker.currentUserId(), "RENOVATION_ACCEPT", "renovation_record:" + id,
                "restoreHouseStatus=" + restore);

        long deposit = ((Number) old.get("deposit_fen")).longValue();
        if (deposit > 0 && old.get("refund_payment_id") == null) {
            Object billIdObj = old.get("deposit_bill_id");
            if (billIdObj == null) {
                throw new BizException(ErrorCode.BUSINESS_RULE, "未找到押金账单，无法退还押金");
            }
            long billId = ((Number) billIdObj).longValue();
            jdbc.update("insert into payment (bill_id, payer_id, channel, trade_no, amount_fen, status, paid_at, remark) "
                            + "values (?, ?, 'CASH', ?, ?, 'REFUNDED', now(), ?)",
                    billId, ownershipChecker.currentUserId(), "RF" + UUID.randomUUID().toString().replace("-", ""),
                    deposit, "装修押金退还 renovation_record:" + id);
            Long paymentId = jdbc.queryForObject("select last_insert_id()", Long.class);
            jdbc.update("update renovation_record set refund_payment_id = ?, refunded_at = now() where id = ?",
                    paymentId, id);
            auditLogService.record(ownershipChecker.currentUserId(), "RENOVATION_DEPOSIT_REFUND",
                    "renovation_record:" + id, "payment=" + paymentId + ",amountFen=" + deposit);
        }
        return detail(id);
    }

    // ---------------- 违规（关联 incident） ----------------

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> violation(Long id, String description) {
        Map<String, Object> old = detail(id);
        String st = String.valueOf(old.get("status"));
        String desc = require(description, "违规描述不能为空");
        String to = flowEngine.transition("RENOVATION", id, st, "VIOLATION", desc);
        String title = "装修违规：" + old.get("owner_name");
        if (old.get("company_name") != null) {
            title += "（" + old.get("company_name") + "）";
        }
        if (title.length() > 100) {
            title = title.substring(0, 100);
        }
        String content = "房屋 " + old.get("building_no") + " " + old.get("room_no") + "：" + desc;
        if (content.length() > 500) {
            content = content.substring(0, 500);
        }
        jdbc.update("insert into incident (title, content, level, status, reporter_id) values (?, ?, 'NORMAL', 'OPEN', ?)",
                title, content, ownershipChecker.currentUserId());
        Long incidentId = jdbc.queryForObject("select last_insert_id()", Long.class);
        jdbc.update("update renovation_record set status = ?, incident_id = ? where id = ?", to, incidentId, id);
        auditLogService.record(ownershipChecker.currentUserId(), "RENOVATION_VIOLATION", "renovation_record:" + id,
                "incident=" + incidentId + ",desc=" + desc);
        return detail(id);
    }

    // ---------------- 工具 ----------------

    private Long resolveHouse(Long houseId) {
        List<Map<String, Object>> rows = jdbc.queryForList("select project_id from house where id = ?", houseId);
        if (rows.isEmpty()) {
            throw new BizException(ErrorCode.NOT_FOUND, "房屋不存在");
        }
        Object pid = rows.get(0).get("project_id");
        if (pid == null) {
            throw new BizException(ErrorCode.BUSINESS_RULE, "房屋未归属任何小区");
        }
        return ((Number) pid).longValue();
    }

    private void checkScope(Long projectId) {
        Long scope = dataScopeService.currentProjectScope();
        if (scope != null && !scope.equals(projectId)) {
            throw new BizException(ErrorCode.FORBIDDEN, "无权操作其它小区的装修记录");
        }
    }

    private String require(String v, String message) {
        if (v == null || v.isBlank()) {
            throw new BizException(ErrorCode.PARAM_REQUIRED, message);
        }
        return v.trim();
    }

    private String blankToNull(String v) {
        return v == null || v.isBlank() ? null : v.trim();
    }

    private Map<String, Object> paged(List<Map<String, Object>> all, int page, int pageSize) {
        int p = page < 1 ? 1 : page;
        int size = pageSize < 1 ? 10 : Math.min(pageSize, 50);
        int from = Math.min((p - 1) * size, all.size());
        int to = Math.min(from + size, all.size());
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("list", all.subList(from, to));
        result.put("total", all.size());
        return result;
    }
}

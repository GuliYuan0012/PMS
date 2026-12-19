package com.pms.service;

import com.pms.common.BizException;
import com.pms.common.ErrorCode;
import com.pms.security.DataScopeService;
import com.pms.security.OwnershipChecker;
import com.pms.security.UserPrincipal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 发票：缴费后申请、管理端开票/作废、按业主/状态查询。 */
@Service
public class InvoiceService {

    private static final Set<String> TYPES = Set.of("NORMAL", "SPECIAL");
    private static final Set<String> STATUSES = Set.of("PENDING", "ISSUED", "CANCELED");

    private final JdbcTemplate jdbc;
    private final FlowEngine flowEngine;
    private final DataScopeService dataScopeService;
    private final OwnershipChecker ownershipChecker;
    private final AuditLogService auditLogService;

    public InvoiceService(JdbcTemplate jdbc, DataScopeService dataScopeService, OwnershipChecker ownershipChecker,
                          AuditLogService auditLogService, FlowEngine flowEngine) {
        this.jdbc = jdbc;
        this.flowEngine = flowEngine;
        this.dataScopeService = dataScopeService;
        this.ownershipChecker = ownershipChecker;
        this.auditLogService = auditLogService;
    }

    private static final String BASE =
            "select i.id, i.project_id, p.name as project_name, i.payment_id, i.bill_id, i.owner_id, "
                    + "u.real_name as owner_name, u.phone as owner_phone, i.house_id, h.building_no, h.room_no, "
                    + "i.title, i.tax_no, i.amount_fen, i.invoice_type, i.status, i.invoice_no, i.issued_at, "
                    + "i.canceled_at, i.remark, i.created_at, i.updated_at "
                    + "from invoice i left join project p on p.id = i.project_id "
                    + "left join sys_user u on u.id = i.owner_id left join house h on h.id = i.house_id where 1=1";

    // ---------------- 申请（住户） ----------------

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> apply(Long paymentId, String title, String taxNo, String invoiceType, Long amountFen) {
        Long userId = ownershipChecker.currentUserId();
        if (paymentId == null) {
            throw new BizException(ErrorCode.PARAM_REQUIRED, "请选择缴费记录");
        }
        String t = require(title, "发票抬头不能为空");
        String type = normType(invoiceType == null || invoiceType.isBlank() ? "NORMAL" : invoiceType);
        String tax = blankToNull(taxNo);
        if ("SPECIAL".equals(type) && tax == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "增值税专用发票必须填写税号");
        }
        List<Map<String, Object>> pays = jdbc.queryForList(
                "select p.id, p.payer_id, p.bill_id, p.amount_fen, p.status, b.house_id, h.project_id "
                        + "from payment p left join bill b on b.id = p.bill_id left join house h on h.id = b.house_id "
                        + "where p.id = ?", paymentId);
        if (pays.isEmpty()) {
            throw new BizException(ErrorCode.NOT_FOUND, "缴费记录不存在");
        }
        Map<String, Object> pay = pays.get(0);
        if (!Long.valueOf(((Number) pay.get("payer_id")).longValue()).equals(userId)) {
            throw new BizException(ErrorCode.FORBIDDEN, "只能为本人的缴费记录申请开票");
        }
        String payStatus = String.valueOf(pay.get("status"));
        if (!"SUCCESS".equals(payStatus) && !"COMPLETED".equals(payStatus)) {
            throw new BizException(ErrorCode.BUSINESS_RULE, "只有缴费成功的记录可以申请开票");
        }
        long payAmount = ((Number) pay.get("amount_fen")).longValue();
        long amount = amountFen == null ? payAmount : amountFen;
        if (amount <= 0) {
            throw new BizException(ErrorCode.PARAM_INVALID, "开票金额必须大于 0");
        }
        if (amount > payAmount) {
            throw new BizException(ErrorCode.BUSINESS_RULE, "开票金额不能超过缴费金额（缴费 " + payAmount + " 分）");
        }
        Integer dup = jdbc.queryForObject(
                "select count(*) from invoice where payment_id = ? and status <> 'CANCELED'",
                Integer.class, paymentId);
        if (dup != null && dup > 0) {
            throw new BizException(ErrorCode.DUPLICATE_SUBMIT, "该缴费记录已申请过开票");
        }
        Long projectId = pay.get("project_id") == null ? null : ((Number) pay.get("project_id")).longValue();
        if (projectId == null) {
            throw new BizException(ErrorCode.BUSINESS_RULE, "缴费记录未关联房屋/小区，无法开票");
        }
        Long billId = pay.get("bill_id") == null ? null : ((Number) pay.get("bill_id")).longValue();
        Long houseId = pay.get("house_id") == null ? null : ((Number) pay.get("house_id")).longValue();
        jdbc.update("insert into invoice (project_id, payment_id, bill_id, owner_id, house_id, title, tax_no, "
                        + "amount_fen, invoice_type, status) values (?, ?, ?, ?, ?, ?, ?, ?, ?, 'PENDING')",
                projectId, paymentId, billId, userId, houseId, t, tax, amount, type);
        Long id = jdbc.queryForObject("select last_insert_id()", Long.class);
        flowEngine.transition("INVOICE", id, "", "CREATE", "申请开票");
        auditLogService.record(userId, "INVOICE_APPLY", "invoice:" + id,
                "payment=" + paymentId + ",amountFen=" + amount + ",type=" + type);
        return detail(id);
    }

    /** 住户自己的发票列表。 */
    @Transactional(readOnly = true)
    public Map<String, Object> myPage(String status, int page, int pageSize) {
        Long userId = ownershipChecker.currentUserId();
        StringBuilder sql = new StringBuilder(BASE);
        sql.append(" and i.owner_id = ?");
        List<Object> args = new ArrayList<>();
        args.add(userId);
        appendStatus(sql, args, status);
        sql.append(" order by i.id desc");
        return paged(jdbc.queryForList(sql.toString(), args.toArray()), page, pageSize);
    }

    // ---------------- 管理端查询 / 开票 / 作废 ----------------

    @Transactional(readOnly = true)
    public Map<String, Object> adminPage(Long projectId, Long ownerId, String status, Long paymentId,
                                         String keyword, int page, int pageSize) {
        StringBuilder sql = new StringBuilder(BASE);
        List<Object> args = new ArrayList<>();
        Long scope = dataScopeService.currentProjectScope();
        if (scope != null) {
            sql.append(" and i.project_id = ?");
            args.add(scope);
        } else if (projectId != null) {
            sql.append(" and i.project_id = ?");
            args.add(projectId);
        }
        if (ownerId != null) {
            sql.append(" and i.owner_id = ?");
            args.add(ownerId);
        }
        if (paymentId != null) {
            sql.append(" and i.payment_id = ?");
            args.add(paymentId);
        }
        appendStatus(sql, args, status);
        if (keyword != null && !keyword.isBlank()) {
            sql.append(" and (i.title like ? or i.tax_no like ? or i.invoice_no like ? or u.real_name like ? or u.phone like ?)");
            String kw = "%" + keyword.trim() + "%";
            args.add(kw);
            args.add(kw);
            args.add(kw);
            args.add(kw);
            args.add(kw);
        }
        sql.append(" order by i.id desc");
        return paged(jdbc.queryForList(sql.toString(), args.toArray()), page, pageSize);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> detail(Long id) {
        List<Map<String, Object>> rows = jdbc.queryForList(BASE + " and i.id = ?", id);
        if (rows.isEmpty()) {
            throw new BizException(ErrorCode.NOT_FOUND, "发票不存在");
        }
        Map<String, Object> row = rows.get(0);
        Long ownerId = ((Number) row.get("owner_id")).longValue();
        if (isResident()) {
            if (!ownerId.equals(ownershipChecker.currentUserId())) {
                throw new BizException(ErrorCode.FORBIDDEN, "无权查看他人的发票");
            }
        } else {
            checkScope(((Number) row.get("project_id")).longValue());
        }
        return row;
    }

    /** 开票：PENDING → ISSUED，发票号唯一。 */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> issue(Long id, String invoiceNo) {
        Map<String, Object> old = detail(id);
        String to = flowEngine.transition("INVOICE", id, String.valueOf(old.get("status")), "ISSUE", "开具发票");
        String no = require(invoiceNo, "发票号不能为空");
        Integer dup = jdbc.queryForObject(
                "select count(*) from invoice where invoice_no = ? and id <> ?", Integer.class, no, id);
        if (dup != null && dup > 0) {
            throw new BizException(ErrorCode.DUPLICATE_SUBMIT, "发票号已存在");
        }
        jdbc.update("update invoice set status = ?, invoice_no = ?, issued_at = now() where id = ?", to, no, id);
        auditLogService.record(ownershipChecker.currentUserId(), "INVOICE_ISSUE", "invoice:" + id,
                "invoiceNo=" + no);
        return detail(id);
    }

    /** 作废：PENDING/ISSUED → CANCELED；作废后该 payment 恢复可申请开票（active_payment_key 变 NULL）。 */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> cancel(Long id, String remark) {
        Map<String, Object> old = detail(id);
        String st = String.valueOf(old.get("status"));
        String to = flowEngine.transition("INVOICE", id, st, "CANCEL", remark == null || remark.isBlank() ? "发票作废" : remark);
        jdbc.update("update invoice set status = ?, canceled_at = now(), remark = ? where id = ?",
                to, blankToNull(remark), id);
        auditLogService.record(ownershipChecker.currentUserId(), "INVOICE_CANCEL", "invoice:" + id,
                "payment=" + old.get("payment_id") + ",from=" + st);
        return detail(id);
    }

    // ---------------- 工具 ----------------

    private boolean isResident() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.getPrincipal() instanceof UserPrincipal p && "RESIDENT".equals(p.role());
    }

    private void appendStatus(StringBuilder sql, List<Object> args, String status) {
        if (status != null && !status.isBlank()) {
            String st = status.trim().toUpperCase();
            if (!STATUSES.contains(st)) {
                throw new BizException(ErrorCode.PARAM_INVALID, "发票状态不合法：" + status);
            }
            sql.append(" and i.status = ?");
            args.add(st);
        }
    }

    private void checkScope(Long projectId) {
        Long scope = dataScopeService.currentProjectScope();
        if (scope != null && !scope.equals(projectId)) {
            throw new BizException(ErrorCode.FORBIDDEN, "无权操作其它小区的发票");
        }
    }

    private String normType(String v) {
        String s = v == null ? "" : v.trim().toUpperCase();
        if (!TYPES.contains(s)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "发票类型只能是 NORMAL 或 SPECIAL");
        }
        return s;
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

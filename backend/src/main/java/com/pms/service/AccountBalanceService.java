package com.pms.service;

import com.pms.common.BizException;
import com.pms.common.ErrorCode;
import com.pms.security.DataScopeService;
import com.pms.security.OwnershipChecker;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 账户余额：充值（生成 payment）、余额抵扣账单（事务 + 账单状态同步）、退款、流水查询。 */
@Service
public class AccountBalanceService {

    private final JdbcTemplate jdbc;
    private final DataScopeService dataScopeService;
    private final OwnershipChecker ownershipChecker;
    private final AuditLogService auditLogService;
    private final BillAdminService billAdminService;
    private final BalanceOps balanceOps;

    public AccountBalanceService(JdbcTemplate jdbc, DataScopeService dataScopeService, OwnershipChecker ownershipChecker,
                                 AuditLogService auditLogService, BillAdminService billAdminService,
                                 BalanceOps balanceOps) {
        this.jdbc = jdbc;
        this.dataScopeService = dataScopeService;
        this.ownershipChecker = ownershipChecker;
        this.auditLogService = auditLogService;
        this.billAdminService = billAdminService;
        this.balanceOps = balanceOps;
    }

    private static final String BASE =
            "select a.id, a.project_id, p.name as project_name, a.house_id, h.building_no, h.unit_no, h.room_no, "
                    + "a.owner_id, u.real_name as owner_name, u.phone as owner_phone, a.balance_fen, a.last_changed_at, "
                    + "a.created_at, a.updated_at from account_balance a "
                    + "left join project p on p.id = a.project_id left join house h on h.id = a.house_id "
                    + "left join sys_user u on u.id = a.owner_id where 1=1";

    // ---------------- 查询 ----------------

    @Transactional(readOnly = true)
    public Map<String, Object> page(Long projectId, String keyword, int page, int pageSize) {
        StringBuilder sql = new StringBuilder(BASE);
        List<Object> args = new ArrayList<>();
        Long scope = dataScopeService.currentProjectScope();
        if (scope != null) {
            sql.append(" and a.project_id = ?");
            args.add(scope);
        } else if (projectId != null) {
            sql.append(" and a.project_id = ?");
            args.add(projectId);
        }
        if (keyword != null && !keyword.isBlank()) {
            sql.append(" and (h.building_no like ? or h.room_no like ? or u.real_name like ? or u.phone like ?)");
            String kw = "%" + keyword.trim() + "%";
            args.add(kw);
            args.add(kw);
            args.add(kw);
            args.add(kw);
        }
        sql.append(" order by a.id desc");
        return paged(jdbc.queryForList(sql.toString(), args.toArray()), page, pageSize);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> detail(Long id) {
        List<Map<String, Object>> rows = jdbc.queryForList(BASE + " and a.id = ?", id);
        if (rows.isEmpty()) {
            throw new BizException(ErrorCode.NOT_FOUND, "余额账户不存在");
        }
        Map<String, Object> row = rows.get(0);
        checkScope(((Number) row.get("project_id")).longValue());
        return row;
    }

    private Map<String, Object> accountRowForUpdate(Long id) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select id, project_id, house_id, owner_id, balance_fen from account_balance where id = ? for update", id);
        if (rows.isEmpty()) {
            throw new BizException(ErrorCode.NOT_FOUND, "余额账户不存在");
        }
        checkScope(((Number) rows.get(0).get("project_id")).longValue());
        return rows.get(0);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> flows(Long accountId, Long billId, Long paymentId, Long projectId,
                                     int page, int pageSize) {
        StringBuilder sql = new StringBuilder(
                "select f.id, f.account_id, f.flow_type, f.direction, f.amount_fen, f.balance_after_fen, "
                        + "f.bill_id, f.payment_id, f.operator_id, u.real_name as operator_name, f.remark, f.created_at "
                        + "from account_flow f join account_balance a on a.id = f.account_id "
                        + "left join sys_user u on u.id = f.operator_id where 1=1");
        List<Object> args = new ArrayList<>();
        Long scope = dataScopeService.currentProjectScope();
        if (scope != null) {
            sql.append(" and a.project_id = ?");
            args.add(scope);
        } else if (projectId != null) {
            sql.append(" and a.project_id = ?");
            args.add(projectId);
        }
        if (accountId != null) {
            sql.append(" and f.account_id = ?");
            args.add(accountId);
        }
        if (billId != null) {
            sql.append(" and f.bill_id = ?");
            args.add(billId);
        }
        if (paymentId != null) {
            sql.append(" and f.payment_id = ?");
            args.add(paymentId);
        }
        sql.append(" order by f.id desc");
        return paged(jdbc.queryForList(sql.toString(), args.toArray()), page, pageSize);
    }

    // ---------------- 开户 ----------------

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> create(Long houseId, Long ownerId, Long projectId) {
        if ((houseId == null) == (ownerId == null)) {
            throw new BizException(ErrorCode.PARAM_REQUIRED, "房屋账户与业主账户必须二选一");
        }
        Long pid;
        if (houseId != null) {
            Integer exists = jdbc.queryForObject("select count(*) from house where id = ?", Integer.class, houseId);
            if (exists == null || exists == 0) {
                throw new BizException(ErrorCode.NOT_FOUND, "房屋不存在");
            }
            pid = jdbc.queryForObject("select project_id from house where id = ?", Long.class, houseId);
            if (pid == null) {
                throw new BizException(ErrorCode.BUSINESS_RULE, "房屋未归属任何小区");
            }
            Integer dup = jdbc.queryForObject(
                    "select count(*) from account_balance where house_id = ?", Integer.class, houseId);
            if (dup != null && dup > 0) {
                throw new BizException(ErrorCode.DUPLICATE_SUBMIT, "该房屋已存在余额账户");
            }
        } else {
            Integer exists = jdbc.queryForObject("select count(*) from sys_user where id = ?", Integer.class, ownerId);
            if (exists == null || exists == 0) {
                throw new BizException(ErrorCode.NOT_FOUND, "业主不存在");
            }
            pid = projectId;
            if (pid == null) {
                List<Long> rows = jdbc.query(
                        "select h.project_id from resident r join house h on h.id = r.house_id "
                                + "where r.user_id = ? and r.status = 'ACTIVE' order by r.id limit 1",
                        (rs, i) -> rs.getLong(1), ownerId);
                pid = rows.isEmpty() ? null : rows.get(0);
            }
            if (pid == null) {
                throw new BizException(ErrorCode.PARAM_REQUIRED, "业主无有效房屋，请选择所属小区");
            }
            Integer dup = jdbc.queryForObject(
                    "select count(*) from account_balance where owner_id = ?", Integer.class, ownerId);
            if (dup != null && dup > 0) {
                throw new BizException(ErrorCode.DUPLICATE_SUBMIT, "该业主已存在余额账户");
            }
        }
        Long scoped = dataScopeService.resolveProjectFilter(pid);
        checkScope(scoped);
        validateProject(scoped);
        jdbc.update("insert into account_balance (project_id, house_id, owner_id, balance_fen) values (?, ?, ?, 0)",
                scoped, houseId, ownerId);
        Long id = jdbc.queryForObject("select last_insert_id()", Long.class);
        auditLogService.record(ownershipChecker.currentUserId(), "ACCOUNT_CREATE", "account_balance:" + id,
                "house=" + houseId + ",owner=" + ownerId);
        return detail(id);
    }

    // ---------------- 充值 ----------------

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> recharge(Long accountId, Long amountFen) {
        Map<String, Object> account = accountRowForUpdate(accountId);
        if (amountFen == null || amountFen <= 0) {
            throw new BizException(ErrorCode.PARAM_INVALID, "充值金额必须大于 0");
        }
        Long houseId = resolveBillingHouse(account);
        if (houseId == null) {
            throw new BizException(ErrorCode.BUSINESS_RULE, "账户未关联可出账房屋，无法充值");
        }
        List<Long> feeItems = jdbc.query("select id from fee_item where name = '账户充值' order by id limit 1",
                (rs, i) -> rs.getLong(1));
        if (feeItems.isEmpty()) {
            throw new BizException(ErrorCode.BUSINESS_RULE, "未配置「账户充值」费用项");
        }
        String period = YearMonth.now().format(DateTimeFormatter.ofPattern("yyyy-MM"));
        billAdminService.generateForHouse(period, feeItems.get(0), houseId, amountFen);
        List<Map<String, Object>> bills = jdbc.queryForList(
                "select id, status, amount_fen from bill where house_id = ? and fee_item_id = ? and period = ? "
                        + "and status <> 'VOID' order by id desc limit 1", houseId, feeItems.get(0), period);
        if (bills.isEmpty()) {
            throw new BizException(ErrorCode.BUSINESS_RULE, "充值账单生成失败");
        }
        long billId = ((Number) bills.get(0).get("id")).longValue();
        long billAmount = ((Number) bills.get(0).get("amount_fen")).longValue();
        Long paymentId = null;
        if (!"PAID".equals(bills.get(0).get("status"))) {
            jdbc.update("update bill set paid_fen = amount_fen, status = 'PAID' where id = ?", billId);
            jdbc.update("insert into payment (bill_id, payer_id, channel, trade_no, amount_fen, status, paid_at, remark) "
                            + "values (?, ?, 'CASH', ?, ?, 'SUCCESS', now(), ?)",
                    billId, ownershipChecker.currentUserId(), "RC" + UUID.randomUUID().toString().replace("-", ""),
                    billAmount, "余额充值 account:" + accountId);
            paymentId = jdbc.queryForObject("select last_insert_id()", Long.class);
        }
        long after = ((Number) account.get("balance_fen")).longValue() + amountFen;
        jdbc.update("update account_balance set balance_fen = ?, last_changed_at = now() where id = ?", after, accountId);
        jdbc.update("insert into account_flow (account_id, flow_type, direction, amount_fen, balance_after_fen, "
                        + "bill_id, payment_id, operator_id, remark) values (?, 'RECHARGE', 'IN', ?, ?, ?, ?, ?, ?)",
                accountId, amountFen, after, billId, paymentId, ownershipChecker.currentUserId(), "余额充值");
        Long flowId = jdbc.queryForObject("select last_insert_id()", Long.class);
        auditLogService.record(ownershipChecker.currentUserId(), "ACCOUNT_RECHARGE", "account_balance:" + accountId,
                "amountFen=" + amountFen + ",balanceAfter=" + after + ",bill=" + billId);
        Map<String, Object> out = detail(accountId);
        out.put("flowId", flowId);
        out.put("billId", billId);
        out.put("paymentId", paymentId);
        return out;
    }

    // ---------------- 抵扣 ----------------

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> deduct(Long accountId, Long billId, Long amountFen) {
        Map<String, Object> account = accountRowForUpdate(accountId);
        if (billId == null) {
            throw new BizException(ErrorCode.PARAM_REQUIRED, "请选择要抵扣的账单");
        }
        List<Map<String, Object>> bills = jdbc.queryForList(
                "select b.id, b.house_id, h.project_id from bill b join house h on h.id = b.house_id where b.id = ?", billId);
        if (bills.isEmpty()) {
            throw new BizException(ErrorCode.NOT_FOUND, "账单不存在");
        }
        Long billHouse = ((Number) bills.get(0).get("house_id")).longValue();
        Long billProject = ((Number) bills.get(0).get("project_id")).longValue();
        if (!billProject.equals(((Number) account.get("project_id")).longValue())) {
            throw new BizException(ErrorCode.FORBIDDEN, "账单与账户不属于同一小区");
        }
        if (account.get("house_id") != null) {
            if (!Long.valueOf(((Number) account.get("house_id")).longValue()).equals(billHouse)) {
                throw new BizException(ErrorCode.FORBIDDEN, "只能用本房屋账户抵扣本房屋账单");
            }
        } else {
            Integer own = jdbc.queryForObject(
                    "select count(*) from resident where house_id = ? and user_id = ? and status = 'ACTIVE'",
                    Integer.class, billHouse, ((Number) account.get("owner_id")).longValue());
            if (own == null || own == 0) {
                throw new BizException(ErrorCode.FORBIDDEN, "只能用本人房屋账单进行抵扣");
            }
        }
        return balanceOps.deduct(accountId, billId, amountFen, ownershipChecker.currentUserId(), "余额抵扣账单");
    }

    // ---------------- 退款 ----------------

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> refund(Long accountId, Long amountFen, String remark) {
        Map<String, Object> account = accountRowForUpdate(accountId);
        if (amountFen == null || amountFen <= 0) {
            throw new BizException(ErrorCode.PARAM_INVALID, "退款金额必须大于 0");
        }
        long balance = ((Number) account.get("balance_fen")).longValue();
        if (amountFen > balance) {
            throw new BizException(ErrorCode.BUSINESS_RULE, "余额不足，无法退款（当前余额 " + balance + " 分）");
        }
        List<Long> bills = jdbc.query(
                "select bill_id from account_flow where account_id = ? and flow_type = 'RECHARGE' and bill_id is not null "
                        + "order by id desc limit 1",
                (rs, i) -> rs.getLong(1), accountId);
        if (bills.isEmpty()) {
            throw new BizException(ErrorCode.BUSINESS_RULE, "该账户暂无充值账单，无法生成退款流水");
        }
        long billId = bills.get(0);
        jdbc.update("insert into payment (bill_id, payer_id, channel, trade_no, amount_fen, status, paid_at, remark) "
                        + "values (?, ?, 'CASH', ?, ?, 'REFUNDED', now(), ?)",
                billId, ownershipChecker.currentUserId(), "RF" + UUID.randomUUID().toString().replace("-", ""),
                amountFen, "余额退款 account:" + accountId);
        Long paymentId = jdbc.queryForObject("select last_insert_id()", Long.class);
        long after = balance - amountFen;
        jdbc.update("update account_balance set balance_fen = ?, last_changed_at = now() where id = ?", after, accountId);
        jdbc.update("insert into account_flow (account_id, flow_type, direction, amount_fen, balance_after_fen, "
                        + "bill_id, payment_id, operator_id, remark) values (?, 'REFUND', 'OUT', ?, ?, ?, ?, ?, ?)",
                accountId, amountFen, after, billId, paymentId, ownershipChecker.currentUserId(),
                blankToNull(remark) == null ? "余额退款" : remark.trim());
        Long flowId = jdbc.queryForObject("select last_insert_id()", Long.class);
        auditLogService.record(ownershipChecker.currentUserId(), "ACCOUNT_REFUND", "account_balance:" + accountId,
                "amountFen=" + amountFen + ",balanceAfter=" + after + ",payment=" + paymentId);
        Map<String, Object> out = detail(accountId);
        out.put("flowId", flowId);
        out.put("billId", billId);
        out.put("paymentId", paymentId);
        return out;
    }

    // ---------------- 工具 ----------------

    private Long resolveBillingHouse(Map<String, Object> account) {
        if (account.get("house_id") != null) {
            return ((Number) account.get("house_id")).longValue();
        }
        if (account.get("owner_id") != null) {
            List<Long> rows = jdbc.query(
                    "select r.house_id from resident r where r.user_id = ? and r.status = 'ACTIVE' order by r.id limit 1",
                    (rs, i) -> rs.getLong(1), ((Number) account.get("owner_id")).longValue());
            return rows.isEmpty() ? null : rows.get(0);
        }
        return null;
    }

    private void validateProject(Long projectId) {
        Integer exists = jdbc.queryForObject(
                "select count(*) from project where id = ? and deleted = 0", Integer.class, projectId);
        if (exists == null || exists == 0) {
            throw new BizException(ErrorCode.NOT_FOUND, "小区不存在");
        }
    }

    private void checkScope(Long projectId) {
        Long scope = dataScopeService.currentProjectScope();
        if (scope != null && !scope.equals(projectId)) {
            throw new BizException(ErrorCode.FORBIDDEN, "无权操作其它小区的账户");
        }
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

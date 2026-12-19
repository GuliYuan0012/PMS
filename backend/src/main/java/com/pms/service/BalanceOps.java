package com.pms.service;

import com.pms.common.BizException;
import com.pms.common.ErrorCode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * 余额抵扣的原子操作：锁账户、扣余额、同步账单、写 payment 流水、写余额流水。
 * 必须在调用方事务内执行（与账单状态更新同事务）。
 */
@Component
public class BalanceOps {

    private final JdbcTemplate jdbc;
    private final AuditLogService auditLogService;

    public BalanceOps(JdbcTemplate jdbc, AuditLogService auditLogService) {
        this.jdbc = jdbc;
        this.auditLogService = auditLogService;
    }

    public Long findHouseAccount(Long houseId) {
        List<Long> rows = jdbc.query("select id from account_balance where house_id = ?",
                (rs, i) -> rs.getLong(1), houseId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    public Long findOwnerAccount(Long ownerId) {
        List<Long> rows = jdbc.query("select id from account_balance where owner_id = ?",
                (rs, i) -> rs.getLong(1), ownerId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    /**
     * 余额抵扣账单。
     *
     * @param amountFen 抵扣金额；为空表示自动抵扣（余额与账单未付金额取小）
     * @return deducted / balanceFen / billStatus / flowId / paymentId / billId
     */
    public Map<String, Object> deduct(Long accountId, Long billId, Long amountFen, Long operatorId, String remark) {
        List<Map<String, Object>> accounts = jdbc.queryForList(
                "select id, project_id, balance_fen, house_id, owner_id from account_balance where id = ? for update",
                accountId);
        if (accounts.isEmpty()) {
            throw new BizException(ErrorCode.NOT_FOUND, "账户不存在");
        }
        Map<String, Object> account = accounts.get(0);
        List<Map<String, Object>> bills = jdbc.queryForList(
                "select id, house_id, amount_fen, paid_fen, status from bill where id = ? for update", billId);
        if (bills.isEmpty()) {
            throw new BizException(ErrorCode.NOT_FOUND, "账单不存在");
        }
        Map<String, Object> bill = bills.get(0);
        String billStatus = String.valueOf(bill.get("status"));
        if ("PAID".equals(billStatus) || "VOID".equals(billStatus)) {
            throw new BizException(ErrorCode.STATE_CONFLICT, "账单已结清或已作废，无法抵扣");
        }
        long balance = ((Number) account.get("balance_fen")).longValue();
        long outstanding = ((Number) bill.get("amount_fen")).longValue() - ((Number) bill.get("paid_fen")).longValue();
        if (outstanding <= 0) {
            throw new BizException(ErrorCode.STATE_CONFLICT, "账单已无未付金额");
        }
        long amount;
        if (amountFen == null) {
            amount = Math.min(balance, outstanding);
        } else {
            amount = amountFen;
        }
        if (amount <= 0) {
            throw new BizException(ErrorCode.PARAM_INVALID, "抵扣金额必须大于 0");
        }
        if (amount > balance) {
            throw new BizException(ErrorCode.BUSINESS_RULE, "余额不足（当前余额 " + balance + " 分）");
        }
        if (amount > outstanding) {
            throw new BizException(ErrorCode.BUSINESS_RULE, "抵扣金额超过账单未付金额（未付 " + outstanding + " 分）");
        }
        long after = balance - amount;
        long newPaid = ((Number) bill.get("paid_fen")).longValue() + amount;
        long billAmount = ((Number) bill.get("amount_fen")).longValue();
        String newBillStatus = newPaid >= billAmount ? "PAID" : "PARTIAL";

        jdbc.update("update account_balance set balance_fen = ?, last_changed_at = now() where id = ?", after, accountId);
        jdbc.update("update bill set paid_fen = ?, status = ? where id = ?", newPaid, newBillStatus, billId);
        jdbc.update("insert into payment (bill_id, payer_id, channel, trade_no, amount_fen, status, paid_at, remark) "
                        + "values (?, ?, 'BANK', ?, ?, 'SUCCESS', now(), ?)",
                billId, operatorId == null ? 0L : operatorId,
                "BL" + UUID.randomUUID().toString().replace("-", ""), amount,
                "余额抵扣账单 bill:" + billId);
        Long paymentId = jdbc.queryForObject("select last_insert_id()", Long.class);
        jdbc.update("insert into account_flow (account_id, flow_type, direction, amount_fen, balance_after_fen, "
                        + "bill_id, payment_id, operator_id, remark) values (?, 'DEDUCT', 'OUT', ?, ?, ?, ?, ?, ?)",
                accountId, amount, after, billId, paymentId, operatorId, remark == null ? "余额抵扣账单" : remark);
        Long flowId = jdbc.queryForObject("select last_insert_id()", Long.class);
        auditLogService.record(operatorId, "BALANCE_DEDUCT", "account_balance:" + accountId,
                "bill=" + billId + ",amountFen=" + amount + ",balanceAfter=" + after);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("accountId", accountId);
        result.put("billId", billId);
        result.put("deductedFen", amount);
        result.put("balanceFen", after);
        result.put("billStatus", newBillStatus);
        result.put("paymentId", paymentId);
        result.put("flowId", flowId);
        return result;
    }
}

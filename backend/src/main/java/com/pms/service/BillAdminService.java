package com.pms.service;

import com.pms.common.BizException;
import com.pms.common.ErrorCode;
import com.pms.security.DataScopeService;
import com.pms.security.OwnershipChecker;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 账单出账与查询（管理端）。 */
@Service
public class BillAdminService {

    private final JdbcTemplate jdbc;
    private final OwnershipChecker ownershipChecker;
    private final AuditLogService auditLogService;
    private final DataScopeService dataScopeService;
    private final BalanceOps balanceOps;
    private final NotificationService notificationService;

    public BillAdminService(JdbcTemplate jdbc, OwnershipChecker ownershipChecker, AuditLogService auditLogService,
                            DataScopeService dataScopeService, BalanceOps balanceOps,
                            NotificationService notificationService) {
        this.jdbc = jdbc;
        this.ownershipChecker = ownershipChecker;
        this.auditLogService = auditLogService;
        this.dataScopeService = dataScopeService;
        this.balanceOps = balanceOps;
        this.notificationService = notificationService;
    }

    /**
     * 按月批量出账：对每套 NORMAL 且有活跃业主的房屋生成一张账单。
     * 已存在同房屋+费用项+账期的有效账单会跳过（库层唯一索引兜底）。
     */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> generate(String period, Long feeItemId) {
        return generate(period, feeItemId, false);
    }

    /** 出账，可选是否用房屋余额自动抵扣新账单。 */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> generate(String period, Long feeItemId, boolean useBalance) {
        if (period == null || !period.matches("\\d{4}-(0[1-9]|1[0-2])")) {
            throw new BizException(ErrorCode.PARAM_INVALID, "账期格式必须是 YYYY-MM");
        }
        var feeRows = jdbc.queryForList(
                "select charge_type, unit_price_fen, enabled from fee_item where id = ?", feeItemId);
        if (feeRows.isEmpty()) {
            throw new BizException(ErrorCode.NOT_FOUND, "费用项不存在");
        }
        String chargeType = (String) feeRows.get(0).get("charge_type");
        long unitPrice = ((Number) feeRows.get(0).get("unit_price_fen")).longValue();

        Long scope = dataScopeService.currentProjectScope();
        List<Map<String, Object>> houses = jdbc.queryForList(
                "select h.id, h.area from house h "
                        + "where h.status in ('NORMAL','OCCUPIED') and (? is null or h.project_id = ?) and exists ("
                        + "  select 1 from resident r where r.house_id = h.id and r.role = 'OWNER' and r.status = 'ACTIVE')",
                scope, scope);
        int inserted = 0;
        int skipped = 0;
        int deducted = 0;
        for (Map<String, Object> h : houses) {
            Long houseId = ((Number) h.get("id")).longValue();
            BigDecimal area = (BigDecimal) h.get("area");
            long amount = "AREA".equals(chargeType)
                    ? area.multiply(BigDecimal.valueOf(unitPrice)).setScale(0, RoundingMode.HALF_UP).longValue()
                    : unitPrice;

            Integer exists = jdbc.queryForObject(
                    "select count(*) from bill where house_id = ? and fee_item_id = ? and period = ? "
                            + "and status not in ('VOID')", Integer.class, houseId, feeItemId, period);
            if (exists != null && exists > 0) {
                skipped++;
                continue;
            }
            jdbc.update("insert into bill (house_id, fee_item_id, `period`, amount_fen, paid_fen, snapshot_area, "
                            + "snapshot_price_fen, due_date, status) "
                            + "values (?, ?, ?, ?, 0, ?, ?, last_day(concat(?, '-01')), 'PENDING')",
                    houseId, feeItemId, period, amount, area, unitPrice, period);
            inserted++;
            if (useBalance) {
                Long accountId = balanceOps.findHouseAccount(houseId);
                if (accountId != null) {
                    Long newBillId = jdbc.queryForObject(
                            "select id from bill where house_id = ? and fee_item_id = ? and period = ? and status <> 'VOID' order by id desc limit 1",
                            Long.class, houseId, feeItemId, period);
                    if (newBillId != null) {
                        balanceOps.deduct(accountId, newBillId, null, ownershipChecker.currentUserId(), "出账自动抵扣");
                        deducted++;
                    }
                }
            }
            notifyBillOwners(houseId, feeItemId, period);
        }
        auditLogService.record(ownershipChecker.currentUserId(), "BILL_GENERATE",
                "period:" + period, "feeItem=" + feeItemId + ",inserted=" + inserted);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("period", period);
        result.put("inserted", inserted);
        result.put("skipped", skipped);
        result.put("deducted", deducted);
        return result;
    }

    /**
     * 为单套房屋生成一张账单（月租车位续费复用同一 fee_item + bill 链路）。
     * 已存在同房屋+费用项+账期的有效账单时跳过（返回 created=false）。
     */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> generateForHouse(String period, Long feeItemId, Long houseId) {
        return generateForHouse(period, feeItemId, houseId, null);
    }

    /** 同上，但允许覆盖金额（例如按合同租金出账）。 */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> generateForHouse(String period, Long feeItemId, Long houseId, Long amountFenOverride) {
        if (period == null || !period.matches("\\d{4}-(0[1-9]|1[0-2])")) {
            throw new BizException(ErrorCode.PARAM_INVALID, "账期格式必须是 YYYY-MM");
        }
        var feeRows = jdbc.queryForList(
                "select charge_type, unit_price_fen, enabled from fee_item where id = ?", feeItemId);
        if (feeRows.isEmpty()) {
            throw new BizException(ErrorCode.NOT_FOUND, "费用项不存在");
        }
        var houseRows = jdbc.queryForList("select id, area, project_id from house where id = ?", houseId);
        if (houseRows.isEmpty()) {
            throw new BizException(ErrorCode.NOT_FOUND, "房屋不存在");
        }
        Long scope = dataScopeService.currentProjectScope();
        Long projectId = ((Number) houseRows.get(0).get("project_id")).longValue();
        if (scope != null && !scope.equals(projectId)) {
            throw new BizException(ErrorCode.FORBIDDEN, "无权为其它小区房屋出账");
        }
        String chargeType = (String) feeRows.get(0).get("charge_type");
        long unitPrice = ((Number) feeRows.get(0).get("unit_price_fen")).longValue();
        BigDecimal area = (BigDecimal) houseRows.get(0).get("area");
        boolean created = insertBillIfAbsent(houseId, area, feeItemId, period, unitPrice, chargeType, amountFenOverride);
        if (created) {
            notifyBillOwners(houseId, feeItemId, period);
        }
        auditLogService.record(ownershipChecker.currentUserId(), "BILL_GENERATE_SINGLE",
                "house:" + houseId + ",period:" + period, "feeItem=" + feeItemId + ",created=" + created);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("period", period);
        result.put("houseId", houseId);
        result.put("created", created);
        result.put("amountFen", amountFenOverride != null ? amountFenOverride : amountFor(chargeType, unitPrice, area));
        return result;
    }


    /** 出账后给房屋业主写站内通知（通知失败不影响出账）。 */
    private void notifyBillOwners(Long houseId, Long feeItemId, String period) {
        try {
            List<Map<String, Object>> bills = jdbc.queryForList(
                    "select id, amount_fen from bill where house_id = ? and fee_item_id = ? and period = ? "
                            + "and status <> 'VOID' order by id desc limit 1", houseId, feeItemId, period);
            if (bills.isEmpty()) {
                return;
            }
            Long billId = ((Number) bills.get(0).get("id")).longValue();
            long amount = ((Number) bills.get(0).get("amount_fen")).longValue();
            List<Map<String, Object>> houseRows = jdbc.queryForList(
                    "select building_no, room_no from house where id = ?", houseId);
            String house = houseRows.isEmpty() ? ("house:" + houseId)
                    : houseRows.get(0).get("building_no") + " " + houseRows.get(0).get("room_no");
            List<Long> owners = jdbc.query(
                    "select user_id from resident where house_id = ? and role = 'OWNER' and status = 'ACTIVE'",
                    (rs, i) -> rs.getLong(1), houseId);
            String content = "房屋 " + house + " 账期 " + period + " 应缴 ¥" + (amount / 100.0) + "，请及时缴纳";
            for (Long uid : owners) {
                notificationService.notify(uid, "BILL", "新账单已出账", content, billId);
            }
        } catch (Exception ex) {
            // 查询通知对象失败也不阻断出账
            auditLogService.record(ownershipChecker.currentUserId(), "BILL_NOTIFY_SKIP", "house:" + houseId, ex.getMessage());
        }
    }

    private boolean insertBillIfAbsent(Long houseId, BigDecimal area, Long feeItemId, String period,
                                       long unitPrice, String chargeType, Long amountFenOverride) {
        Integer exists = jdbc.queryForObject(
                "select count(*) from bill where house_id = ? and fee_item_id = ? and period = ? "
                        + "and status not in ('VOID')", Integer.class, houseId, feeItemId, period);
        if (exists != null && exists > 0) {
            return false;
        }
        long amount = amountFenOverride != null ? amountFenOverride : amountFor(chargeType, unitPrice, area);
        jdbc.update("insert into bill (house_id, fee_item_id, `period`, amount_fen, paid_fen, snapshot_area, "
                        + "snapshot_price_fen, due_date, status) "
                        + "values (?, ?, ?, ?, 0, ?, ?, last_day(concat(?, '-01')), 'PENDING')",
                houseId, feeItemId, period, amount, area, unitPrice, period);
        return true;
    }

    private long amountFor(String chargeType, long unitPrice, BigDecimal area) {
        return "AREA".equals(chargeType)
                ? area.multiply(BigDecimal.valueOf(unitPrice)).setScale(0, RoundingMode.HALF_UP).longValue()
                : unitPrice;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> list(String period, String status, Long houseId, int page, int pageSize) {
        int p = page < 1 ? 1 : page;
        int size = pageSize < 1 ? 20 : Math.min(pageSize, 50);
        Long scope = dataScopeService.currentProjectScope();
        StringBuilder sql = new StringBuilder(
                "select b.id, b.house_id, h.building_no, h.unit_no, h.room_no, b.fee_item_id, f.name as fee_name, "
                        + "b.`period`, b.amount_fen, b.paid_fen, b.due_date, b.status "
                        + "from bill b left join house h on h.id = b.house_id left join fee_item f on f.id = b.fee_item_id where 1=1");
        List<Object> args = new java.util.ArrayList<>();
        if (scope != null) {
            sql.append(" and h.project_id = ?");
            args.add(scope);
        }
        if (period != null && !period.isBlank()) {
            sql.append(" and b.`period` = ?");
            args.add(period);
        }
        if (status != null && !status.isBlank()) {
            sql.append(" and b.status = ?");
            args.add(status);
        }
        if (houseId != null) {
            sql.append(" and b.house_id = ?");
            args.add(houseId);
        }
        sql.append(" order by b.id desc");
        List<Map<String, Object>> all = jdbc.queryForList(sql.toString(), args.toArray());
        int from = Math.min((p - 1) * size, all.size());
        int to = Math.min(from + size, all.size());
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("list", all.subList(from, to));
        result.put("total", all.size());
        return result;
    }
}
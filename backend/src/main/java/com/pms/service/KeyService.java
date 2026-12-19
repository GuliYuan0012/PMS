package com.pms.service;

import com.pms.common.BizException;
import com.pms.common.ErrorCode;
import com.pms.security.DataScopeService;
import com.pms.security.OwnershipChecker;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 房屋钥匙：登记、借出/归还、按房屋查询、逾期未还提醒。 */
@Service
public class KeyService {

    private static final Set<String> TYPES = Set.of("DOOR", "UNIT", "MAILBOX");
    private static final Set<String> STATUSES = Set.of("IN_STOCK", "LENT");
    private static final int DEFAULT_DUE_DAYS = 3;

    private final JdbcTemplate jdbc;
    private final DataScopeService dataScopeService;
    private final OwnershipChecker ownershipChecker;
    private final AuditLogService auditLogService;

    public KeyService(JdbcTemplate jdbc, DataScopeService dataScopeService, OwnershipChecker ownershipChecker,
                      AuditLogService auditLogService) {
        this.jdbc = jdbc;
        this.dataScopeService = dataScopeService;
        this.ownershipChecker = ownershipChecker;
        this.auditLogService = auditLogService;
    }

    private static final String BASE_SELECT =
            "select k.id, k.project_id, p.name as project_name, k.house_id, h.building_no, h.unit_no, h.room_no, "
                    + "k.key_type, k.quantity, k.available_quantity, k.keeper, k.borrower, k.borrowed_at, "
                    + "k.returned_at, k.due_at, k.status, k.created_at, k.updated_at "
                    + "from key_record k join house h on h.id = k.house_id "
                    + "left join project p on p.id = k.project_id where 1=1";

    // ---------------- 查询 ----------------

    @Transactional(readOnly = true)
    public Map<String, Object> page(Long projectId, Long houseId, String status, String keyword,
                                    int page, int pageSize) {
        StringBuilder sql = new StringBuilder(BASE_SELECT);
        List<Object> args = new ArrayList<>();
        Long scope = dataScopeService.currentProjectScope();
        if (scope != null) {
            sql.append(" and k.project_id = ?");
            args.add(scope);
        } else if (projectId != null) {
            sql.append(" and k.project_id = ?");
            args.add(projectId);
        }
        if (houseId != null) {
            sql.append(" and k.house_id = ?");
            args.add(houseId);
        }
        if (status != null && !status.isBlank()) {
            sql.append(" and k.status = ?");
            args.add(status.trim().toUpperCase());
        }
        if (keyword != null && !keyword.isBlank()) {
            sql.append(" and (k.keeper like ? or k.borrower like ? or h.building_no like ? or h.room_no like ?)");
            String kw = "%" + keyword.trim() + "%";
            args.add(kw);
            args.add(kw);
            args.add(kw);
            args.add(kw);
        }
        sql.append(" order by k.id desc");
        return paged(jdbc.queryForList(sql.toString(), args.toArray()), page, pageSize);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> detail(Long id) {
        List<Map<String, Object>> rows = jdbc.queryForList(BASE_SELECT + " and k.id = ?", id);
        if (rows.isEmpty()) {
            throw new BizException(ErrorCode.NOT_FOUND, "钥匙记录不存在");
        }
        Map<String, Object> row = rows.get(0);
        checkScope(((Number) row.get("project_id")).longValue());
        return row;
    }

    /** 逾期未还列表（借出中且应归还时间已过）。 */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> overdue() {
        StringBuilder sql = new StringBuilder(BASE_SELECT);
        sql.append(" and k.status = 'LENT' and k.due_at is not null and k.due_at < now()");
        List<Object> args = new ArrayList<>();
        Long scope = dataScopeService.currentProjectScope();
        if (scope != null) {
            sql.append(" and k.project_id = ?");
            args.add(scope);
        }
        sql.append(" order by k.due_at asc");
        return jdbc.queryForList(sql.toString(), args.toArray());
    }

    // ---------------- 登记 / 修改 / 删除 ----------------

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> register(Long houseId, String keyType, Integer quantity, String keeper) {
        if (houseId == null || quantity == null) {
            throw new BizException(ErrorCode.PARAM_REQUIRED, "房屋与数量不能为空");
        }
        String type = normType(keyType);
        if (quantity <= 0) {
            throw new BizException(ErrorCode.PARAM_INVALID, "数量必须大于 0");
        }
        Long projectId = resolveHouse(houseId);
        checkScope(projectId);
        jdbc.update("insert into key_record (project_id, house_id, key_type, quantity, available_quantity, keeper, status) "
                        + "values (?, ?, ?, ?, ?, ?, 'IN_STOCK')",
                projectId, houseId, type, quantity, quantity, blankToNull(keeper));
        Long id = jdbc.queryForObject("select last_insert_id()", Long.class);
        auditLogService.record(ownershipChecker.currentUserId(), "KEY_REGISTER", "key_record:" + id,
                "house=" + houseId + ",type=" + type + ",qty=" + quantity);
        return detail(id);
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> update(Long id, String keyType, Integer quantity, String keeper) {
        Map<String, Object> old = detail(id);
        if (!"IN_STOCK".equals(old.get("status"))) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION, "钥匙借出中，不能修改登记信息");
        }
        String type = normType(keyType);
        if (quantity == null || quantity <= 0) {
            throw new BizException(ErrorCode.PARAM_INVALID, "数量必须大于 0");
        }
        jdbc.update("update key_record set key_type = ?, quantity = ?, available_quantity = ?, keeper = ? where id = ?",
                type, quantity, quantity, blankToNull(keeper), id);
        auditLogService.record(ownershipChecker.currentUserId(), "KEY_UPDATE", "key_record:" + id, "qty=" + quantity);
        return detail(id);
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        Map<String, Object> old = detail(id);
        if ("LENT".equals(old.get("status"))) {
            throw new BizException(ErrorCode.BUSINESS_RULE, "钥匙借出中，禁止删除");
        }
        jdbc.update("delete from key_record where id = ?", id);
        auditLogService.record(ownershipChecker.currentUserId(), "KEY_DELETE", "key_record:" + id,
                "house=" + old.get("house_id"));
    }

    // ---------------- 借出 / 归还 ----------------

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> borrow(Long id, String borrower, Integer quantity, LocalDateTime dueAt) {
        Map<String, Object> old = detail(id);
        String who = require(borrower, "借出人不能为空");
        int qty = quantity == null ? 1 : quantity;
        if (qty <= 0) {
            throw new BizException(ErrorCode.PARAM_INVALID, "借出数量必须大于 0");
        }
        int available = ((Number) old.get("available_quantity")).intValue();
        if (available <= 0) {
            throw new BizException(ErrorCode.BUSINESS_RULE, "当前无可用钥匙，无法借出");
        }
        if (qty > available) {
            throw new BizException(ErrorCode.BUSINESS_RULE, "借出数量超过当前可用数量（可用 " + available + "）");
        }
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime due = dueAt == null ? now.plusDays(DEFAULT_DUE_DAYS) : dueAt;
        if (due.isBefore(now)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "应归还时间不能早于当前时间");
        }
        int after = available - qty;
        jdbc.update("update key_record set available_quantity = ?, borrower = ?, borrowed_at = ?, returned_at = null, "
                        + "due_at = ?, status = 'LENT' where id = ?",
                after, who, now, due, id);
        auditLogService.record(ownershipChecker.currentUserId(), "KEY_BORROW", "key_record:" + id,
                "borrower=" + who + ",qty=" + qty + ",dueAt=" + due);
        return detail(id);
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> returnKey(Long id, Integer quantity) {
        Map<String, Object> old = detail(id);
        if (!"LENT".equals(old.get("status"))) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION, "该钥匙当前不在借出状态");
        }
        int total = ((Number) old.get("quantity")).intValue();
        int available = ((Number) old.get("available_quantity")).intValue();
        int outstanding = total - available;
        int qty = quantity == null ? outstanding : quantity;
        if (qty <= 0) {
            throw new BizException(ErrorCode.PARAM_INVALID, "归还数量必须大于 0");
        }
        if (qty > outstanding) {
            throw new BizException(ErrorCode.BUSINESS_RULE, "归还数量超过借出数量（未还 " + outstanding + "）");
        }
        int after = available + qty;
        LocalDateTime now = LocalDateTime.now();
        String newStatus = after >= total ? "IN_STOCK" : "LENT";
        jdbc.update("update key_record set available_quantity = ?, returned_at = ?, due_at = ?, status = ? where id = ?",
                after, now, newStatus.equals("IN_STOCK") ? null : old.get("due_at"), newStatus, id);
        auditLogService.record(ownershipChecker.currentUserId(), "KEY_RETURN", "key_record:" + id,
                "qty=" + qty + ",status=" + newStatus);
        return detail(id);
    }

    // ---------------- 逾期提醒 ----------------

    /** 每天 09:05 检查逾期未还钥匙，写提醒审计。 */
    @Transactional(rollbackFor = Exception.class)
    public int overdueScheduled() {
        Map<String, Object> out = remindOverdueOnce();
        return ((Number) out.get("reminded")).intValue();
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> runOverdueCheck() {
        return remindOverdueOnce();
    }

    /** 幂等：同一钥匙同一天只提醒一次（重复触发/多实例不重复写提醒审计）。 */
    private Map<String, Object> remindOverdueOnce() {
        List<Map<String, Object>> list = overdue();
        int reminded = 0;
        for (Map<String, Object> k : list) {
            String target = "key_record:" + k.get("id");
            Integer exists = jdbc.queryForObject(
                    "select count(*) from audit_logs where action = 'KEY_OVERDUE_REMIND' and target = ? and created_at >= curdate()",
                    Integer.class, target);
            if (exists != null && exists > 0) {
                continue;
            }
            auditLogService.record(ownershipChecker.currentUserId(), "KEY_OVERDUE_REMIND",
                    target, "dueAt=" + k.get("due_at") + ",borrower=" + k.get("borrower"));
            reminded++;
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("overdue", list.size());
        out.put("reminded", reminded);
        return out;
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
            throw new BizException(ErrorCode.FORBIDDEN, "无权操作其它小区的钥匙记录");
        }
    }

    private String normType(String v) {
        String s = v == null ? "" : v.trim().toUpperCase();
        if (!TYPES.contains(s)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "钥匙类型不合法：" + v);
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

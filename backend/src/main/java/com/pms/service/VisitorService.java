package com.pms.service;

import com.pms.audit.Audit;
import com.pms.common.BizException;
import com.pms.common.SensitiveMasker;
import com.pms.common.ErrorCode;
import com.pms.security.DataScopeService;
import com.pms.security.OwnershipChecker;
import java.security.SecureRandom;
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

/** 访客预约：业主发起、物业审核、保安核验、每小时过期。 */
@Service
public class VisitorService {

    private static final Set<String> ACTIVE_DUP_STATUS = Set.of("REGISTERED", "APPROVED", "ENTERED");

    private final JdbcTemplate jdbc;
    private final FlowEngine flowEngine;
    private final OwnershipChecker ownershipChecker;
    private final AuditLogService auditLogService;
    private final DataScopeService dataScopeService;
    private final NotificationService notificationService;
    private final ConfigService configService;
    private final SecureRandom random = new SecureRandom();

    public VisitorService(JdbcTemplate jdbc, OwnershipChecker ownershipChecker, AuditLogService auditLogService,
                           DataScopeService dataScopeService, NotificationService notificationService,
                           ConfigService configService, FlowEngine flowEngine) {
        this.jdbc = jdbc;
        this.flowEngine = flowEngine;
        this.ownershipChecker = ownershipChecker;
        this.auditLogService = auditLogService;
        this.dataScopeService = dataScopeService;
        this.notificationService = notificationService;
        this.configService = configService;
    }

    // ---------------- 业主预约 ----------------

    /** 业主为本人有效房屋发起访客预约，返回带 6 位预约码的记录。 */
    @Transactional(rollbackFor = Exception.class)
    @Audit(module = "visitor", action = "VISITOR_REGISTER", target = "visitor")
    public Map<String, Object> register(Long houseId, String visitorName, String visitorPhone, LocalDateTime visitAt) {
        Long userId = ownershipChecker.currentUserId();
        if (houseId == null) {
            throw new BizException(ErrorCode.PARAM_REQUIRED, "请选择被访房屋");
        }
        Integer owned = jdbc.queryForObject(
                "select count(*) from resident where house_id = ? and user_id = ? and status = 'ACTIVE'",
                Integer.class, houseId, userId);
        if (owned == null || owned == 0) {
            throw new BizException(ErrorCode.FORBIDDEN, "只能为本人名下房屋预约访客");
        }
        if (visitorName == null || visitorName.isBlank()) {
            throw new BizException(ErrorCode.PARAM_REQUIRED, "访客姓名不能为空");
        }
        if (visitorPhone == null || !visitorPhone.trim().matches("^1\\d{10}$")) {
            throw new BizException(ErrorCode.PARAM_INVALID, "访客手机号格式不正确");
        }
        if (visitAt == null || visitAt.isBefore(LocalDateTime.now().minusMinutes(1))) {
            throw new BizException(ErrorCode.PARAM_INVALID, "来访时间不能早于当前时间");
        }
        // 同访客（手机号）+ 同房屋 + 同一时间段（同一小时）不允许重复预约
        LocalDateTime slotStart = visitAt.withMinute(0).withSecond(0).withNano(0);
        int slotMinutes = Math.max(1, configService.getInt("visitor.slot-minutes", 60));
        LocalDateTime slotEnd = slotStart.plusMinutes(slotMinutes);
        Integer dup = jdbc.queryForObject(
                "select count(*) from visitor where house_id = ? and visitor_phone = ? "
                        + "and visit_at >= ? and visit_at < ? and status in ('REGISTERED','APPROVED','ENTERED')",
                Integer.class, houseId, visitorPhone.trim(), slotStart, slotEnd);
        if (dup != null && dup > 0) {
            throw new BizException(ErrorCode.DUPLICATE_SUBMIT, "该访客同一时间段已预约该房屋");
        }

        String passCode = generatePassCode();
        jdbc.update("insert into visitor (house_id, visitor_name, visitor_phone, pass_code, visit_at, status, operator_id) "
                        + "values (?, ?, ?, ?, ?, 'REGISTERED', ?)",
                houseId, visitorName.trim(), visitorPhone.trim(), passCode, visitAt, userId);
        Long id = jdbc.queryForObject("select last_insert_id()", Long.class);
        flowEngine.transition("VISITOR", id, "", "REGISTER", "访客预约");
        return detail(id);
    }

    /** 修改预约（仅 REGISTERED 状态、本人房屋），不可改预约码。 */
    @Transactional(rollbackFor = Exception.class)
    @Audit(module = "visitor", action = "VISITOR_UPDATE", target = "visitor")
    public Map<String, Object> update(Long id, String visitorName, String visitorPhone, LocalDateTime visitAt) {
        Map<String, Object> row = requireOwned(id);
        if (!"REGISTERED".equals(row.get("status"))) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION, "只有待审核的预约可以修改");
        }
        if (visitorName == null || visitorName.isBlank()) {
            throw new BizException(ErrorCode.PARAM_REQUIRED, "访客姓名不能为空");
        }
        if (visitorPhone == null || !visitorPhone.trim().matches("^1\\d{10}$")) {
            throw new BizException(ErrorCode.PARAM_INVALID, "访客手机号格式不正确");
        }
        if (visitAt == null || visitAt.isBefore(LocalDateTime.now().minusMinutes(1))) {
            throw new BizException(ErrorCode.PARAM_INVALID, "来访时间不能早于当前时间");
        }
        Long houseId = ((Number) row.get("house_id")).longValue();
        LocalDateTime slotStart = visitAt.withMinute(0).withSecond(0).withNano(0);
        int slotMinutes = Math.max(1, configService.getInt("visitor.slot-minutes", 60));
        LocalDateTime slotEnd = slotStart.plusMinutes(slotMinutes);
        Integer dup = jdbc.queryForObject(
                "select count(*) from visitor where house_id = ? and visitor_phone = ? and id <> ? "
                        + "and visit_at >= ? and visit_at < ? and status in ('REGISTERED','APPROVED','ENTERED')",
                Integer.class, houseId, visitorPhone.trim(), id, slotStart, slotEnd);
        if (dup != null && dup > 0) {
            throw new BizException(ErrorCode.DUPLICATE_SUBMIT, "该访客同一时间段已预约该房屋");
        }
        jdbc.update("update visitor set visitor_name = ?, visitor_phone = ?, visit_at = ? where id = ?",
                visitorName.trim(), visitorPhone.trim(), visitAt, id);
        return detail(id);
    }

    /** 业主撤销未审核的预约（软状态改为 REJECTED 由业主操作）。 */
    @Transactional(rollbackFor = Exception.class)
    @Audit(module = "visitor", action = "VISITOR_CANCEL", target = "visitor")
    public void cancel(Long id) {
        Map<String, Object> row = requireOwned(id);
        String to = flowEngine.transition("VISITOR", id, String.valueOf(row.get("status")), "CANCEL", "住户取消预约");
        jdbc.update("update visitor set status = ?, operator_id = ? where id = ?",
                to, ownershipChecker.currentUserId(), id);
    }

    /** 业主查看自己名下房屋的访客记录。 */
    @Transactional(readOnly = true)
    public Map<String, Object> myVisitors(Long userId, String status, int page, int pageSize) {
        StringBuilder sql = new StringBuilder(
                "select v.*, h.building_no, h.room_no from visitor v left join house h on h.id = v.house_id "
                        + "where v.house_id in (select house_id from resident where user_id = ? and status = 'ACTIVE')");
        List<Object> args = new ArrayList<>();
        args.add(userId);
        if (status != null && !status.isBlank()) {
            sql.append(" and v.status = ?");
            args.add(status);
        }
        sql.append(" order by v.id desc");
        List<Map<String, Object>> rows = jdbc.queryForList(sql.toString(), args.toArray());
        SensitiveMasker.maskRows(rows, "visitor_phone");
        return paged(rows, page, pageSize);
    }

    // ---------------- 物业审核 ----------------

    @Transactional(readOnly = true)
    public Map<String, Object> adminList(String status, String keyword, int page, int pageSize) {
        StringBuilder sql = new StringBuilder(
                "select v.*, h.building_no, h.room_no, u.real_name as owner_name, u.phone as owner_phone "
                        + "from visitor v left join house h on h.id = v.house_id "
                        + "left join resident r on r.house_id = v.house_id and r.role = 'OWNER' and r.status = 'ACTIVE' "
                        + "left join sys_user u on u.id = r.user_id where 1=1");
        List<Object> args = new ArrayList<>();
        if (status != null && !status.isBlank()) {
            sql.append(" and v.status = ?");
            args.add(status);
        }
        dataScopeService.appendProjectScope(sql, "h.project_id", args);
        if (keyword != null && !keyword.isBlank()) {
            sql.append(" and (v.visitor_name like ? or v.visitor_phone like ? or v.pass_code like ?)");
            String kw = "%" + keyword.trim() + "%";
            args.add(kw);
            args.add(kw);
            args.add(kw);
        }
        sql.append(" order by v.id desc");
        List<Map<String, Object>> rows = jdbc.queryForList(sql.toString(), args.toArray());
        SensitiveMasker.maskRows(rows, "visitor_phone", "owner_phone");
        return paged(rows, page, pageSize);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> detail(Long id) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select v.*, h.building_no, h.room_no from visitor v left join house h on h.id = v.house_id where v.id = ?", id);
        if (rows.isEmpty()) {
            throw new BizException(ErrorCode.NOT_FOUND, "访客预约不存在");
        }
        return rows.get(0);
    }

    /** 物业审核：REGISTERED → APPROVED / REJECTED。 */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> review(Long id, String action) {
        Map<String, Object> row = detail(id);
        String act;
        if ("approve".equalsIgnoreCase(action)) {
            act = "APPROVE";
        } else if ("reject".equalsIgnoreCase(action)) {
            act = "REJECT";
        } else {
            throw new BizException(ErrorCode.PARAM_INVALID, "action 只能是 approve 或 reject");
        }
        String to = flowEngine.transition("VISITOR", id, String.valueOf(row.get("status")), act, null);
        jdbc.update("update visitor set status = ?, operator_id = ? where id = ?",
                to, ownershipChecker.currentUserId(), id);
        auditLogService.record(ownershipChecker.currentUserId(),
                "approve".equalsIgnoreCase(action) ? "VISITOR_APPROVE" : "VISITOR_REJECT",
                "visitor:" + id, "");
        try {
            Long houseId = ((Number) row.get("house_id")).longValue();
            List<Long> users = jdbc.query(
                    "select user_id from resident where house_id = ? and status = 'ACTIVE'",
                    (rs, i) -> rs.getLong(1), houseId);
            boolean ok = "approve".equalsIgnoreCase(action);
            notificationService.sendBatch(users, NotificationType.SYSTEM,
                    ok ? "访客预约已通过" : "访客预约已拒绝",
                    "访客 " + row.get("visitor_name") + " 的预约" + (ok ? "已通过审核，来访时间 " + row.get("visit_at") : "已被拒绝"),
                    id);
        } catch (Exception ex) {
            // 通知失败不阻断审核
        }
        return detail(id);
    }

    // ---------------- 门岗核验 ----------------

    /** 按预约码查状态并标记已到访（APPROVED → ENTERED）。 */
    @Transactional(rollbackFor = Exception.class)
    @Audit(module = "visitor", action = "VISITOR_VERIFY", target = "visitor")
    public Map<String, Object> verify(String passCode) {
        if (passCode == null || passCode.isBlank()) {
            throw new BizException(ErrorCode.PARAM_REQUIRED, "请输入预约码");
        }
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select v.*, h.building_no, h.room_no from visitor v left join house h on h.id = v.house_id "
                        + "where v.pass_code = ?", passCode.trim());
        if (rows.isEmpty()) {
            throw new BizException(ErrorCode.NOT_FOUND, "预约码无效");
        }
        Map<String, Object> row = rows.get(0);
        String status = (String) row.get("status");
        Long id = ((Number) row.get("id")).longValue();
        String to = flowEngine.transition("VISITOR", id, status, "ENTER", "核验入场");
        jdbc.update("update visitor set status = ?, operator_id = ? where id = ?", to, ownershipChecker.currentUserId(), id);
        return detail(id);
    }

    // ---------------- 定时任务 ----------------

    /** 每小时把过期未到访的预约置为 EXPIRED。 */
    @Transactional(rollbackFor = Exception.class)
    public int expireOverdue() {
        int expireHours = configService.getInt("visitor.expire-hours", 2);
        List<Map<String, Object>> overdue = jdbc.queryForList(
                "select id, status from visitor where status in ('REGISTERED','APPROVED') "
                        + "and visit_at < date_sub(now(), interval ? hour)", expireHours);
        for (Map<String, Object> v : overdue) {
            Long vid = ((Number) v.get("id")).longValue();
            String to = flowEngine.transitionSystem("VISITOR", vid, String.valueOf(v.get("status")), "EXPIRE", "预约超时自动过期");
            jdbc.update("update visitor set status = ? where id = ?", to, vid);
        }
        int expired = overdue.size();
        if (expired > 0) {
            // 定时任务无登录上下文，审计记录归属到超管账号（1 = DataSeeder 超管约定 id）
            auditLogService.record(1L, "VISITOR_EXPIRE", "visitor", "expired=" + expired);
        }
        return expired;
    }

    // ---------------- 工具 ----------------

    private Map<String, Object> requireOwned(Long id) {
        Map<String, Object> row = detail(id);
        Long ownerId = ownershipChecker.currentUserId();
        Long houseId = ((Number) row.get("house_id")).longValue();
        Integer owned = jdbc.queryForObject(
                "select count(*) from resident where house_id = ? and user_id = ? and status = 'ACTIVE'",
                Integer.class, houseId, ownerId);
        if (owned == null || owned == 0) {
            throw new BizException(ErrorCode.FORBIDDEN, "只能操作本人名下房屋的访客预约");
        }
        return row;
    }

    private String generatePassCode() {
        for (int i = 0; i < 20; i++) {
            String code = String.format("%06d", random.nextInt(1_000_000));
            Integer exists = jdbc.queryForObject(
                    "select count(*) from visitor where pass_code = ?", Integer.class, code);
            if (exists == null || exists == 0) {
                return code;
            }
        }
        throw new BizException(ErrorCode.INTERNAL_ERROR, "预约码生成失败，请稍后重试");
    }

    private Map<String, Object> paged(List<Map<String, Object>> all, int page, int pageSize) {
        int p = page < 1 ? 1 : page;
        int size = pageSize < 1 ? 20 : Math.min(pageSize, 50);
        int from = Math.min((p - 1) * size, all.size());
        int to = Math.min(from + size, all.size());
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("list", all.subList(from, to));
        result.put("total", all.size());
        return result;
    }
}
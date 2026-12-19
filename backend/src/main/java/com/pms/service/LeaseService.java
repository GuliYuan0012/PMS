package com.pms.service;

import com.pms.common.BizException;
import com.pms.common.ErrorCode;
import com.pms.security.DataScopeService;
import com.pms.security.OwnershipChecker;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 租赁合同：CRUD、到期提醒、终止释放房屋、按周期生成租金账单（复用 fee_item + bill 出账链路）。 */
@Service
public class LeaseService {

    private static final Set<String> CYCLES = Set.of("MONTHLY", "QUARTERLY", "YEARLY");
    private static final Set<String> STATUSES = Set.of("ACTIVE", "EXPIRED", "TERMINATED");
    private static final String IMG_PATH = "^/uploads/[A-Za-z0-9_./-]+$";
    private static final int REMIND_DAYS = 30;

    private final JdbcTemplate jdbc;
    private final FlowEngine flowEngine;
    private final DataScopeService dataScopeService;
    private final OwnershipChecker ownershipChecker;
    private final AuditLogService auditLogService;
    private final BillAdminService billAdminService;
    private final NotificationService notificationService;
    private final ConfigService configService;
    private final FileService fileService;

    public LeaseService(JdbcTemplate jdbc, DataScopeService dataScopeService, OwnershipChecker ownershipChecker,
                        AuditLogService auditLogService, BillAdminService billAdminService,
                        NotificationService notificationService, ConfigService configService, FileService fileService, FlowEngine flowEngine) {
        this.jdbc = jdbc;
        this.flowEngine = flowEngine;
        this.dataScopeService = dataScopeService;
        this.ownershipChecker = ownershipChecker;
        this.auditLogService = auditLogService;
        this.billAdminService = billAdminService;
        this.notificationService = notificationService;
        this.configService = configService;
        this.fileService = fileService;
    }

    // ---------------- 查询 ----------------

    @Transactional(readOnly = true)
    public Map<String, Object> page(Long projectId, Long houseId, Long lesseeResidentId, String status,
                                    String keyword, int page, int pageSize) {
        StringBuilder sql = new StringBuilder(
                "select c.id, c.project_id, p.name as project_name, c.house_id, h.building_no, h.unit_no, h.room_no, "
                        + "c.lessor_name, c.lessee_resident_id, u.real_name as lessee_name, u.phone as lessee_phone, "
                        + "c.start_date, c.end_date, c.rent_fen, c.deposit_fen, c.pay_cycle, c.status, "
                        + "c.attachment_urls, c.terminated_at, c.created_at, c.updated_at "
                        + "from lease_contract c join house h on h.id = c.house_id "
                        + "left join project p on p.id = c.project_id "
                        + "left join resident r on r.id = c.lessee_resident_id "
                        + "left join sys_user u on u.id = r.user_id where 1=1");
        List<Object> args = new ArrayList<>();
        Long scope = dataScopeService.currentProjectScope();
        if (scope != null) {
            sql.append(" and c.project_id = ?");
            args.add(scope);
        } else if (projectId != null) {
            sql.append(" and c.project_id = ?");
            args.add(projectId);
        }
        if (houseId != null) {
            sql.append(" and c.house_id = ?");
            args.add(houseId);
        }
        if (lesseeResidentId != null) {
            sql.append(" and c.lessee_resident_id = ?");
            args.add(lesseeResidentId);
        }
        if (status != null && !status.isBlank()) {
            sql.append(" and c.status = ?");
            args.add(status.trim().toUpperCase());
        }
        if (keyword != null && !keyword.isBlank()) {
            sql.append(" and (c.lessor_name like ? or u.real_name like ? or u.phone like ? or h.room_no like ?)");
            String kw = "%" + keyword.trim() + "%";
            args.add(kw);
            args.add(kw);
            args.add(kw);
            args.add(kw);
        }
        sql.append(" order by c.id desc");
        return paged(jdbc.queryForList(sql.toString(), args.toArray()), page, pageSize);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> detail(Long id) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select c.id, c.project_id, p.name as project_name, c.house_id, h.building_no, h.unit_no, h.room_no, "
                        + "c.lessor_name, c.lessee_resident_id, u.real_name as lessee_name, u.phone as lessee_phone, "
                        + "c.start_date, c.end_date, c.rent_fen, c.deposit_fen, c.pay_cycle, c.status, "
                        + "c.attachment_urls, c.terminated_at, c.created_at, c.updated_at "
                        + "from lease_contract c join house h on h.id = c.house_id "
                        + "left join project p on p.id = c.project_id "
                        + "left join resident r on r.id = c.lessee_resident_id "
                        + "left join sys_user u on u.id = r.user_id where c.id = ?", id);
        if (rows.isEmpty()) {
            throw new BizException(ErrorCode.NOT_FOUND, "合同不存在");
        }
        Map<String, Object> row = rows.get(0);
        checkScope(((Number) row.get("project_id")).longValue());
        return row;
    }

    /** 到期前 30 天提醒列表。 */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> expiring(Integer days) {
        int configured = configService.getInt("lease.expiry-remind-days", REMIND_DAYS);
        int d = days == null || days < 1 ? Math.min(Math.max(configured, 1), 365) : Math.min(days, 365);
        StringBuilder sql = new StringBuilder(
                "select c.id, c.project_id, p.name as project_name, c.house_id, h.building_no, h.room_no, "
                        + "c.lessor_name, c.lessee_resident_id, u.real_name as lessee_name, u.phone as lessee_phone, "
                        + "c.end_date, c.rent_fen, c.status "
                        + "from lease_contract c join house h on h.id = c.house_id "
                        + "left join project p on p.id = c.project_id "
                        + "left join resident r on r.id = c.lessee_resident_id "
                        + "left join sys_user u on u.id = r.user_id "
                        + "where c.status = 'ACTIVE' and c.end_date between curdate() and date_add(curdate(), interval ? day)");
        List<Object> args = new ArrayList<>();
        args.add(d);
        Long scope = dataScopeService.currentProjectScope();
        if (scope != null) {
            sql.append(" and c.project_id = ?");
            args.add(scope);
        }
        sql.append(" order by c.end_date asc");
        return jdbc.queryForList(sql.toString(), args.toArray());
    }

    // ---------------- 写操作 ----------------

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> create(String lessorName, Long houseId, Long lesseeResidentId, LocalDate startDate,
                                      LocalDate endDate, Long rentFen, Long depositFen, String payCycle,
                                      List<String> attachments) {
        String lessor = require(lessorName, "出租人不能为空");
        if (houseId == null || lesseeResidentId == null || startDate == null || endDate == null || rentFen == null) {
            throw new BizException(ErrorCode.PARAM_REQUIRED, "房屋、承租人、租期、租金均为必填");
        }
        Long projectId = resolveHouse(houseId);
        checkScope(projectId);
        validateDates(startDate, endDate);
        if (rentFen <= 0) {
            throw new BizException(ErrorCode.PARAM_INVALID, "租金必须大于 0");
        }
        long deposit = depositFen == null ? 0L : depositFen;
        if (deposit < 0) {
            throw new BizException(ErrorCode.PARAM_INVALID, "押金不能为负数");
        }
        String cycle = normCycle(payCycle == null || payCycle.isBlank() ? "MONTHLY" : payCycle);
        validateLessee(lesseeResidentId, houseId);
        String urls = normalizeAttachments(attachments);
        checkOverlap(houseId, startDate, endDate, null);

        jdbc.update("insert into lease_contract (project_id, house_id, lessor_name, lessee_resident_id, start_date, "
                        + "end_date, rent_fen, deposit_fen, pay_cycle, status, attachment_urls) "
                        + "values (?, ?, ?, ?, ?, ?, ?, ?, ?, 'ACTIVE', ?)",
                projectId, houseId, lessor, lesseeResidentId, startDate, endDate, rentFen, deposit, cycle, urls);
        Long id = jdbc.queryForObject("select last_insert_id()", Long.class);
        // 附件 URL 统一登记到 attachment 表（biz_type=LEASE, biz_id=合同ID）
        fileService.registerUrls("LEASE", id, urls, ownershipChecker.currentUserId());
        flowEngine.transition("LEASE_CONTRACT", id, "", "CREATE", "创建合同");
        auditLogService.record(ownershipChecker.currentUserId(), "LEASE_CREATE", "lease_contract:" + id,
                "house=" + houseId + ",lessor=" + lessor + ",rentFen=" + rentFen);
        return detail(id);
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> update(Long id, String lessorName, Long lesseeResidentId, LocalDate startDate,
                                      LocalDate endDate, Long rentFen, Long depositFen, String payCycle,
                                      List<String> attachments) {
        Map<String, Object> old = detail(id);
        if (!"ACTIVE".equals(old.get("status"))) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION, "只有生效中的合同可以修改");
        }
        Long houseId = ((Number) old.get("house_id")).longValue();
        String lessor = require(lessorName, "出租人不能为空");
        if (lesseeResidentId == null || startDate == null || endDate == null || rentFen == null) {
            throw new BizException(ErrorCode.PARAM_REQUIRED, "承租人、租期、租金均为必填");
        }
        validateDates(startDate, endDate);
        if (rentFen <= 0) {
            throw new BizException(ErrorCode.PARAM_INVALID, "租金必须大于 0");
        }
        long deposit = depositFen == null ? 0L : depositFen;
        if (deposit < 0) {
            throw new BizException(ErrorCode.PARAM_INVALID, "押金不能为负数");
        }
        String cycle = normCycle(payCycle == null || payCycle.isBlank() ? "MONTHLY" : payCycle);
        validateLessee(lesseeResidentId, houseId);
        String urls = normalizeAttachments(attachments);
        checkOverlap(houseId, startDate, endDate, id);

        jdbc.update("update lease_contract set lessor_name = ?, lessee_resident_id = ?, start_date = ?, end_date = ?, "
                        + "rent_fen = ?, deposit_fen = ?, pay_cycle = ?, attachment_urls = ? where id = ?",
                lessor, lesseeResidentId, startDate, endDate, rentFen, deposit, cycle, urls, id);
        // 更新后同步登记附件
        fileService.registerUrls("LEASE", id, urls, ownershipChecker.currentUserId());
        auditLogService.record(ownershipChecker.currentUserId(), "LEASE_UPDATE", "lease_contract:" + id, lessor);
        return detail(id);
    }

    /** 终止合同：状态置 TERMINATED，并释放房屋状态（OCCUPIED/NORMAL -> VACANT）。 */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> terminate(Long id) {
        Map<String, Object> old = detail(id);
        String from = String.valueOf(old.get("status"));
        String to = flowEngine.transition("LEASE_CONTRACT", id, from, "TERMINATE", "终止合同");
        Long houseId = ((Number) old.get("house_id")).longValue();
        jdbc.update("update lease_contract set status = ?, terminated_at = now() where id = ?", to, id);
        jdbc.update("update house set status = 'VACANT' where id = ? and status in ('NORMAL','OCCUPIED')", houseId);
        auditLogService.record(ownershipChecker.currentUserId(), "LEASE_TERMINATE", "lease_contract:" + id,
                "house=" + houseId + ",releaseHouse=VACANT");
        return detail(id);
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        Map<String, Object> old = detail(id);
        if ("ACTIVE".equals(old.get("status"))) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION, "生效中的合同不能删除，请先终止");
        }
        jdbc.update("delete from lease_contract where id = ?", id);
        auditLogService.record(ownershipChecker.currentUserId(), "LEASE_DELETE", "lease_contract:" + id,
                "house=" + old.get("house_id"));
    }

    // ---------------- 定时任务：到期提醒 / 自动到期 ----------------

    /** 每天 08:25：自动把已过租期的合同置为 EXPIRED 并释放房屋；对 30 天内到期的写提醒审计。 */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> expiryScheduled() {
        return runExpiryCheck();
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> runExpiryCheck() {
        List<Long> expired = jdbc.query(
                "select id from lease_contract where status = 'ACTIVE' and end_date < curdate()",
                (rs, i) -> rs.getLong(1));
        for (Long cid : expired) {
            List<Long> houseIds = jdbc.query("select house_id from lease_contract where id = ?",
                    (rs, i) -> rs.getLong(1), cid);
            String to = flowEngine.transitionSystem("LEASE_CONTRACT", cid, "ACTIVE", "EXPIRE", "合同到期自动过期");
            jdbc.update("update lease_contract set status = ? where id = ?", to, cid);
            if (!houseIds.isEmpty()) {
                jdbc.update("update house set status = 'VACANT' where id = ? and status in ('NORMAL','OCCUPIED')",
                        houseIds.get(0));
            }
            auditLogService.record(ownershipChecker.currentUserId(), "LEASE_AUTO_EXPIRE", "lease_contract:" + cid, "");
            notifyLessee(cid, "租赁合同已到期", "合同 #" + cid + " 已到期，房屋已释放，请及时办理续签或退租", cid);
        }
        List<Map<String, Object>> due = expiring(null);
        int reminded = 0;
        for (Map<String, Object> c : due) {
            Long cid = ((Number) c.get("id")).longValue();
            // 幂等：同一合同同一天只提醒一次（重复触发/多实例不重复写提醒与通知）
            Integer exists = jdbc.queryForObject(
                    "select count(*) from audit_logs where action = 'LEASE_EXPIRY_REMIND' and target = ? and created_at >= curdate()",
                    Integer.class, "lease_contract:" + cid);
            if (exists != null && exists > 0) {
                continue;
            }
            auditLogService.record(ownershipChecker.currentUserId(), "LEASE_EXPIRY_REMIND",
                    "lease_contract:" + cid, "endDate=" + c.get("end_date"));
            notifyLessee(cid, "租赁合同即将到期", "合同 #" + cid + " 将于 " + c.get("end_date") + " 到期，请及时续签", cid);
            reminded++;
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("expired", expired.size());
        out.put("reminded", reminded);
        return out;
    }


    /** 给合同承租人写站内通知（找不到接收人就跳过）。 */
    private void notifyLessee(Long contractId, String title, String content, Long bizId) {
        try {
            List<Long> users = jdbc.query(
                    "select u.id from lease_contract c join resident r on r.id = c.lessee_resident_id "
                            + "join sys_user u on u.id = r.user_id where c.id = ?",
                    (rs, i) -> rs.getLong(1), contractId);
            if (!users.isEmpty()) {
                notificationService.notify(users.get(0), "SYSTEM", title, content, bizId);
            }
        } catch (Exception ex) {
            // 通知失败不阻断到期任务
        }
    }

    // ---------------- 租金账单（复用 bill 出账） ----------------

    /** 按合同周期生成租金账单；金额使用合同租金，费用项复用 fee_item「租金」。 */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> generateBills(Long contractId) {
        Map<String, Object> c = detail(contractId);
        if (!"ACTIVE".equals(c.get("status"))) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION, "只有生效中的合同可以生成租金账单");
        }
        Long houseId = ((Number) c.get("house_id")).longValue();
        long rentFen = ((Number) c.get("rent_fen")).longValue();
        String cycle = String.valueOf(c.get("pay_cycle"));
        LocalDate start = LocalDate.parse(String.valueOf(c.get("start_date")).substring(0, 10));
        LocalDate end = LocalDate.parse(String.valueOf(c.get("end_date")).substring(0, 10));
        List<Long> feeItems = jdbc.query("select id from fee_item where name = '租金' order by id limit 1",
                (rs, i) -> rs.getLong(1));
        if (feeItems.isEmpty()) {
            throw new BizException(ErrorCode.BUSINESS_RULE, "未配置「租金」费用项");
        }
        Long feeItemId = feeItems.get(0);
        int step = switch (cycle) {
            case "QUARTERLY" -> 3;
            case "YEARLY" -> 12;
            default -> 1;
        };
        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("yyyy-MM");
        YearMonth cur = YearMonth.from(start);
        YearMonth last = YearMonth.from(end);
        List<String> periods = new ArrayList<>();
        int created = 0;
        int skipped = 0;
        while (!cur.isAfter(last)) {
            String period = cur.format(fmt);
            periods.add(period);
            Map<String, Object> bill = billAdminService.generateForHouse(period, feeItemId, houseId, rentFen);
            if (Boolean.TRUE.equals(bill.get("created"))) {
                created++;
            } else {
                skipped++;
            }
            cur = cur.plusMonths(step);
        }
        auditLogService.record(ownershipChecker.currentUserId(), "LEASE_BILL_GENERATE", "lease_contract:" + contractId,
                "periods=" + String.join(",", periods) + ",created=" + created + ",skipped=" + skipped);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("contractId", contractId);
        out.put("periods", periods);
        out.put("created", created);
        out.put("skipped", skipped);
        out.put("rentFen", rentFen);
        out.put("feeItemId", feeItemId);
        return out;
    }

    // ---------------- 校验 / 工具 ----------------

    private Long resolveHouse(Long houseId) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select project_id from house where id = ?", houseId);
        if (rows.isEmpty()) {
            throw new BizException(ErrorCode.NOT_FOUND, "房屋不存在");
        }
        Object pid = rows.get(0).get("project_id");
        if (pid == null) {
            throw new BizException(ErrorCode.BUSINESS_RULE, "房屋未归属任何小区，无法创建合同");
        }
        return ((Number) pid).longValue();
    }

    private void validateLessee(Long residentId, Long houseId) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select id, house_id, status from resident where id = ?", residentId);
        if (rows.isEmpty()) {
            throw new BizException(ErrorCode.NOT_FOUND, "承租人（住户记录）不存在");
        }
        if (!"ACTIVE".equals(rows.get(0).get("status"))) {
            throw new BizException(ErrorCode.BUSINESS_RULE, "承租人住户关系已失效");
        }
        if (!((Number) rows.get(0).get("house_id")).equals(houseId)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "承租人必须是该房屋的住户（请先绑定住户）");
        }
    }

    private void validateDates(LocalDate start, LocalDate end) {
        if (end.isBefore(start)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "租期结束日期不能早于开始日期");
        }
    }

    /** 同一房屋同一时间段不能有两份生效合同。 */
    private void checkOverlap(Long houseId, LocalDate start, LocalDate end, Long excludeId) {
        Integer count = jdbc.queryForObject(
                "select count(*) from lease_contract where house_id = ? and status = 'ACTIVE' "
                        + "and start_date <= ? and end_date >= ? and (? is null or id <> ?)",
                Integer.class, houseId, end, start, excludeId, excludeId);
        if (count != null && count > 0) {
            throw new BizException(ErrorCode.DUPLICATE_SUBMIT, "该房屋在所选时间段内已有生效合同");
        }
    }

    private String normalizeAttachments(List<String> attachments) {
        if (attachments == null || attachments.isEmpty()) {
            return null;
        }
        if (attachments.size() > 9) {
            throw new BizException(ErrorCode.PARAM_INVALID, "附件最多 9 个");
        }
        List<String> cleaned = new ArrayList<>();
        for (String a : attachments) {
            if (a == null || !a.matches(IMG_PATH)) {
                throw new BizException(ErrorCode.PARAM_INVALID, "附件地址不合法：" + a);
            }
            cleaned.add(a);
        }
        return String.join(",", cleaned);
    }

    private void checkScope(Long projectId) {
        Long scope = dataScopeService.currentProjectScope();
        if (scope != null && !scope.equals(projectId)) {
            throw new BizException(ErrorCode.FORBIDDEN, "无权操作其它小区的合同");
        }
    }

    private String normCycle(String v) {
        String s = v == null ? "" : v.trim().toUpperCase();
        if (!CYCLES.contains(s)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "付款周期不合法：" + v);
        }
        return s;
    }

    private String require(String v, String message) {
        if (v == null || v.isBlank()) {
            throw new BizException(ErrorCode.PARAM_REQUIRED, message);
        }
        return v.trim();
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

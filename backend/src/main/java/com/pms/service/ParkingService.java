package com.pms.service;

import com.pms.common.BizException;
import com.pms.common.ErrorCode;
import com.pms.security.DataScopeService;
import com.pms.security.OwnershipChecker;
import java.time.Duration;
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

/** 车位/车辆/临停计费/出入记录。月租续费复用现有 fee_item + bill 生成链路。 */
@Service
public class ParkingService {

    private static final Set<String> SPACE_TYPES = Set.of("OWNERSHIP", "RENT", "TEMP");
    private static final Set<String> SPACE_STATUSES = Set.of("FREE", "RENTED", "SOLD", "OCCUPIED");
    private static final Set<String> VEHICLE_TYPES = Set.of("OWNER", "MONTHLY", "TEMP");
    private static final Set<String> VEHICLE_STATUSES = Set.of("ACTIVE", "DISABLED");
    private static final String PLATE_PATTERN = "^[\\u4e00-\\u9fa5][A-Z][A-Z0-9]{4,6}$";

    private final JdbcTemplate jdbc;
    private final DataScopeService dataScopeService;
    private final OwnershipChecker ownershipChecker;
    private final AuditLogService auditLogService;
    private final BillAdminService billAdminService;

    public ParkingService(JdbcTemplate jdbc, DataScopeService dataScopeService, OwnershipChecker ownershipChecker,
                          AuditLogService auditLogService, BillAdminService billAdminService) {
        this.jdbc = jdbc;
        this.dataScopeService = dataScopeService;
        this.ownershipChecker = ownershipChecker;
        this.auditLogService = auditLogService;
        this.billAdminService = billAdminService;
    }

    // ================= 车位 =================

    @Transactional(readOnly = true)
    public Map<String, Object> spacePage(Long projectId, String spaceType, String status, String keyword,
                                         int page, int pageSize) {
        StringBuilder sql = new StringBuilder(
                "select s.id, s.code, s.project_id, p.name as project_name, s.space_type, s.house_id, "
                        + "h.building_no, h.room_no, s.status, s.created_at, s.updated_at "
                        + "from parking_space s left join project p on p.id = s.project_id "
                        + "left join house h on h.id = s.house_id where 1=1");
        List<Object> args = new ArrayList<>();
        Long scope = dataScopeService.currentProjectScope();
        if (scope != null) {
            sql.append(" and s.project_id = ?");
            args.add(scope);
        } else if (projectId != null) {
            sql.append(" and s.project_id = ?");
            args.add(projectId);
        }
        if (spaceType != null && !spaceType.isBlank()) {
            sql.append(" and s.space_type = ?");
            args.add(spaceType.trim().toUpperCase());
        }
        if (status != null && !status.isBlank()) {
            sql.append(" and s.status = ?");
            args.add(status.trim().toUpperCase());
        }
        if (keyword != null && !keyword.isBlank()) {
            sql.append(" and s.code like ?");
            args.add("%" + keyword.trim() + "%");
        }
        sql.append(" order by s.id desc");
        return paged(jdbc.queryForList(sql.toString(), args.toArray()), page, pageSize);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> spaceDetail(Long id) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select s.id, s.code, s.project_id, p.name as project_name, s.space_type, s.house_id, "
                        + "h.building_no, h.room_no, s.status, s.created_at, s.updated_at "
                        + "from parking_space s left join project p on p.id = s.project_id "
                        + "left join house h on h.id = s.house_id where s.id = ?", id);
        if (rows.isEmpty()) {
            throw new BizException(ErrorCode.NOT_FOUND, "车位不存在");
        }
        Map<String, Object> row = rows.get(0);
        checkScope(((Number) row.get("project_id")).longValue());
        return row;
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> createSpace(String code, Long projectId, String spaceType, Long houseId, String status) {
        String c = require(code, "车位编号不能为空");
        String type = normSpaceType(spaceType == null || spaceType.isBlank() ? "RENT" : spaceType);
        String st = normSpaceStatus(status == null || status.isBlank() ? "FREE" : status);
        Long pid = dataScopeService.resolveProjectFilter(projectId);
        if (pid == null) {
            throw new BizException(ErrorCode.PARAM_REQUIRED, "请选择所属小区");
        }
        validateProject(pid);
        validateHouse(houseId, pid);
        Integer dup = jdbc.queryForObject(
                "select count(*) from parking_space where project_id = ? and code = ?", Integer.class, pid, c);
        if (dup != null && dup > 0) {
            throw new BizException(ErrorCode.DUPLICATE_SUBMIT, "该小区已存在相同编号的车位");
        }
        jdbc.update("insert into parking_space (code, project_id, space_type, house_id, status) values (?, ?, ?, ?, ?)",
                c, pid, type, houseId, st);
        Long id = jdbc.queryForObject("select last_insert_id()", Long.class);
        auditLogService.record(ownershipChecker.currentUserId(), "PARKING_SPACE_CREATE", "parking_space:" + id, c);
        return spaceDetail(id);
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> updateSpace(Long id, String code, String spaceType, Long houseId, String status) {
        Map<String, Object> old = spaceDetail(id);
        Long pid = ((Number) old.get("project_id")).longValue();
        String c = require(code, "车位编号不能为空");
        String type = normSpaceType(spaceType);
        String st = normSpaceStatus(status);
        validateHouse(houseId, pid);
        Integer dup = jdbc.queryForObject(
                "select count(*) from parking_space where project_id = ? and code = ? and id <> ?",
                Integer.class, pid, c, id);
        if (dup != null && dup > 0) {
            throw new BizException(ErrorCode.DUPLICATE_SUBMIT, "该小区已存在相同编号的车位");
        }
        jdbc.update("update parking_space set code = ?, space_type = ?, house_id = ?, status = ? where id = ?",
                c, type, houseId, st, id);
        auditLogService.record(ownershipChecker.currentUserId(), "PARKING_SPACE_UPDATE", "parking_space:" + id, c);
        return spaceDetail(id);
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteSpace(Long id) {
        Map<String, Object> space = spaceDetail(id);
        Integer vehicles = jdbc.queryForObject(
                "select count(*) from vehicle where space_id = ?", Integer.class, id);
        if (vehicles != null && vehicles > 0) {
            throw new BizException(ErrorCode.BUSINESS_RULE, "该车位仍绑定 " + vehicles + " 辆车，禁止删除");
        }
        jdbc.update("delete from parking_space where id = ?", id);
        auditLogService.record(ownershipChecker.currentUserId(), "PARKING_SPACE_DELETE", "parking_space:" + id,
                String.valueOf(space.get("code")));
    }

    // ================= 车辆 =================

    @Transactional(readOnly = true)
    public Map<String, Object> vehiclePage(Long projectId, String vehicleType, String status, String keyword,
                                           int page, int pageSize) {
        StringBuilder sql = new StringBuilder(
                "select v.id, v.plate_no, v.vehicle_type, v.project_id, p.name as project_name, v.space_id, "
                        + "s.code as space_code, v.house_id, h.building_no, h.room_no, v.owner_name, v.owner_phone, "
                        + "v.valid_until, v.status, v.created_at, v.updated_at "
                        + "from vehicle v left join project p on p.id = v.project_id "
                        + "left join parking_space s on s.id = v.space_id "
                        + "left join house h on h.id = v.house_id where 1=1");
        List<Object> args = new ArrayList<>();
        Long scope = dataScopeService.currentProjectScope();
        if (scope != null) {
            sql.append(" and v.project_id = ?");
            args.add(scope);
        } else if (projectId != null) {
            sql.append(" and v.project_id = ?");
            args.add(projectId);
        }
        if (vehicleType != null && !vehicleType.isBlank()) {
            sql.append(" and v.vehicle_type = ?");
            args.add(vehicleType.trim().toUpperCase());
        }
        if (status != null && !status.isBlank()) {
            sql.append(" and v.status = ?");
            args.add(status.trim().toUpperCase());
        }
        if (keyword != null && !keyword.isBlank()) {
            sql.append(" and (v.plate_no like ? or v.owner_name like ?)");
            args.add("%" + keyword.trim().toUpperCase() + "%");
            args.add("%" + keyword.trim() + "%");
        }
        sql.append(" order by v.id desc");
        return paged(jdbc.queryForList(sql.toString(), args.toArray()), page, pageSize);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> vehicleDetail(Long id) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select v.id, v.plate_no, v.vehicle_type, v.project_id, p.name as project_name, v.space_id, "
                        + "s.code as space_code, v.house_id, h.building_no, h.room_no, v.owner_name, v.owner_phone, "
                        + "v.valid_until, v.status, v.created_at, v.updated_at "
                        + "from vehicle v left join project p on p.id = v.project_id "
                        + "left join parking_space s on s.id = v.space_id "
                        + "left join house h on h.id = v.house_id where v.id = ?", id);
        if (rows.isEmpty()) {
            throw new BizException(ErrorCode.NOT_FOUND, "车辆不存在");
        }
        Map<String, Object> row = rows.get(0);
        checkScope(((Number) row.get("project_id")).longValue());
        return row;
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> createVehicle(String plateNo, String vehicleType, Long projectId, Long spaceId,
                                             Long houseId, String ownerName, String ownerPhone,
                                             LocalDate validUntil, String status) {
        String plate = normPlate(plateNo);
        String type = normVehicleType(vehicleType == null || vehicleType.isBlank() ? "TEMP" : vehicleType);
        String st = normVehicleStatus(status == null || status.isBlank() ? "ACTIVE" : status);
        Long pid = resolveVehicleProject(projectId, spaceId, houseId);
        validateTarget(spaceId, houseId, pid);
        if ("MONTHLY".equals(type) && validUntil == null) {
            throw new BizException(ErrorCode.PARAM_REQUIRED, "月租车辆必须填写有效期");
        }
        Integer dup = jdbc.queryForObject(
                "select count(*) from vehicle where plate_no = ?", Integer.class, plate);
        if (dup != null && dup > 0) {
            throw new BizException(ErrorCode.DUPLICATE_SUBMIT, "该车牌号已登记");
        }
        jdbc.update("insert into vehicle (plate_no, vehicle_type, project_id, space_id, house_id, owner_name, owner_phone, valid_until, status) "
                        + "values (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                plate, type, pid, spaceId, houseId, blankToNull(ownerName), blankToNull(ownerPhone), validUntil, st);
        Long id = jdbc.queryForObject("select last_insert_id()", Long.class);
        auditLogService.record(ownershipChecker.currentUserId(), "VEHICLE_CREATE", "vehicle:" + id, plate);
        return vehicleDetail(id);
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> updateVehicle(Long id, String plateNo, String vehicleType, Long spaceId, Long houseId,
                                             String ownerName, String ownerPhone, LocalDate validUntil, String status) {
        Map<String, Object> old = vehicleDetail(id);
        Long pid = ((Number) old.get("project_id")).longValue();
        String plate = normPlate(plateNo);
        String type = normVehicleType(vehicleType);
        String st = normVehicleStatus(status);
        validateTarget(spaceId, houseId, pid);
        if ("MONTHLY".equals(type) && validUntil == null) {
            throw new BizException(ErrorCode.PARAM_REQUIRED, "月租车辆必须填写有效期");
        }
        Integer dup = jdbc.queryForObject(
                "select count(*) from vehicle where plate_no = ? and id <> ?", Integer.class, plate, id);
        if (dup != null && dup > 0) {
            throw new BizException(ErrorCode.DUPLICATE_SUBMIT, "该车牌号已登记");
        }
        jdbc.update("update vehicle set plate_no = ?, vehicle_type = ?, space_id = ?, house_id = ?, owner_name = ?, "
                        + "owner_phone = ?, valid_until = ?, status = ? where id = ?",
                plate, type, spaceId, houseId, blankToNull(ownerName), blankToNull(ownerPhone), validUntil, st, id);
        auditLogService.record(ownershipChecker.currentUserId(), "VEHICLE_UPDATE", "vehicle:" + id, plate);
        return vehicleDetail(id);
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteVehicle(Long id) {
        Map<String, Object> v = vehicleDetail(id);
        Integer inParking = jdbc.queryForObject(
                "select count(*) from parking_entry_log where vehicle_id = ? and status = 'IN_PARKING'",
                Integer.class, id);
        if (inParking != null && inParking > 0) {
            throw new BizException(ErrorCode.BUSINESS_RULE, "该车辆仍在场内，禁止删除");
        }
        jdbc.update("delete from vehicle where id = ?", id);
        auditLogService.record(ownershipChecker.currentUserId(), "VEHICLE_DELETE", "vehicle:" + id,
                String.valueOf(v.get("plate_no")));
    }

    // ================= 月租续费（复用 fee_item + bill） =================

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> renew(Long vehicleId, int months) {
        if (months < 1 || months > 24) {
            throw new BizException(ErrorCode.PARAM_INVALID, "续费月数必须在 1~24 之间");
        }
        Map<String, Object> v = vehicleDetail(vehicleId);
        if ("DISABLED".equals(v.get("status"))) {
            throw new BizException(ErrorCode.BUSINESS_RULE, "停用车辆不能续费");
        }
        Long projectId = ((Number) v.get("project_id")).longValue();
        Long houseId = v.get("house_id") == null ? null : ((Number) v.get("house_id")).longValue();
        if (houseId == null && v.get("space_id") != null) {
            List<Long> rows = jdbc.query(
                    "select house_id from parking_space where id = ?",
                    (rs, i) -> {
                        long x = rs.getLong(1);
                        return rs.wasNull() ? null : x;
                    }, ((Number) v.get("space_id")).longValue());
            if (!rows.isEmpty()) {
                houseId = rows.get(0);
            }
        }
        if (houseId == null) {
            throw new BizException(ErrorCode.BUSINESS_RULE, "车辆未绑定房屋或房屋车位，无法生成续费账单");
        }
        Map<String, Object> rule = getRule(projectId);
        Long feeItemId = ((Number) rule.get("monthly_fee_item_id")).longValue();

        LocalDate today = LocalDate.now();
        LocalDate oldValid = v.get("valid_until") == null ? null
                : LocalDate.parse(String.valueOf(v.get("valid_until")).substring(0, 10));
        LocalDate base = (oldValid != null && !oldValid.isBefore(today)) ? oldValid : today;
        // 账期：有效期内从有效期次月开始出账；已过期从当月开始
        YearMonth first = (oldValid != null && oldValid.isAfter(today))
                ? YearMonth.from(oldValid).plusMonths(1) : YearMonth.from(today);
        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("yyyy-MM");
        List<String> periods = new ArrayList<>();
        int created = 0;
        int skipped = 0;
        for (int i = 0; i < months; i++) {
            String period = first.plusMonths(i).format(fmt);
            periods.add(period);
            Map<String, Object> bill = billAdminService.generateForHouse(period, feeItemId, houseId);
            if (Boolean.TRUE.equals(bill.get("created"))) {
                created++;
            } else {
                skipped++;
            }
        }
        LocalDate newValid = base.plusMonths(months);
        jdbc.update("update vehicle set vehicle_type = 'MONTHLY', status = 'ACTIVE', valid_until = ? where id = ?",
                newValid, vehicleId);
        auditLogService.record(ownershipChecker.currentUserId(), "PARKING_RENEW", "vehicle:" + vehicleId,
                "plate=" + v.get("plate_no") + ",months=" + months + ",periods=" + String.join(",", periods)
                        + ",feeItem=" + feeItemId);
        Map<String, Object> result = vehicleDetail(vehicleId);
        result.put("renewPeriods", periods);
        result.put("billsCreated", created);
        result.put("billsSkipped", skipped);
        return result;
    }

    // ================= 到期降级临停 =================

    /** 每小时兜底：月租已过期的车自动降级为临停。 */
    @Scheduled(cron = "0 15 * * * ?")
    @Transactional(rollbackFor = Exception.class)
    public void downgradeScheduled() {
        downgradeExpired();
    }

    @Transactional(rollbackFor = Exception.class)
    public int downgradeExpired() {
        int n = jdbc.update("update vehicle set vehicle_type = 'TEMP' "
                + "where vehicle_type = 'MONTHLY' and status = 'ACTIVE' "
                + "and (valid_until is null or valid_until < curdate())");
        if (n > 0) {
            auditLogService.record(ownershipChecker.currentUserId(), "PARKING_DOWNGRADE", "vehicle", "downgraded=" + n);
        }
        return n;
    }

    // ================= 计费规则 =================

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> getRule(Long projectId) {
        Long pid = resolveProject(projectId);
        jdbc.update("insert ignore into parking_fee_rule (project_id) values (?)", pid);
        return jdbc.queryForMap(
                "select id, project_id, free_minutes, hourly_fee_fen, daily_cap_fen, monthly_fee_item_id, updated_at "
                        + "from parking_fee_rule where project_id = ?", pid);
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> updateRule(Long projectId, Integer freeMinutes, Long hourlyFeeFen,
                                          Long dailyCapFen, Long monthlyFeeItemId) {
        Long pid = resolveProject(projectId);
        int free = freeMinutes == null ? 30 : freeMinutes;
        long hourly = hourlyFeeFen == null ? 500 : hourlyFeeFen;
        long cap = dailyCapFen == null ? 5000 : dailyCapFen;
        long feeItem = monthlyFeeItemId == null ? 6 : monthlyFeeItemId;
        if (free < 0 || hourly < 0 || cap < 0) {
            throw new BizException(ErrorCode.PARAM_INVALID, "计费参数不能为负数");
        }
        Integer feeExists = jdbc.queryForObject("select count(*) from fee_item where id = ?", Integer.class, feeItem);
        if (feeExists == null || feeExists == 0) {
            throw new BizException(ErrorCode.PARAM_INVALID, "月租费用项不存在：" + feeItem);
        }
        jdbc.update("insert into parking_fee_rule (project_id, free_minutes, hourly_fee_fen, daily_cap_fen, monthly_fee_item_id, updated_by) "
                        + "values (?, ?, ?, ?, ?, ?) on duplicate key update free_minutes = values(free_minutes), "
                        + "hourly_fee_fen = values(hourly_fee_fen), daily_cap_fen = values(daily_cap_fen), "
                        + "monthly_fee_item_id = values(monthly_fee_item_id), updated_by = values(updated_by)",
                pid, free, hourly, cap, feeItem, ownershipChecker.currentUserId());
        auditLogService.record(ownershipChecker.currentUserId(), "PARKING_RULE_UPDATE", "parking_fee_rule:" + pid,
                "free=" + free + ",hourly=" + hourly + ",cap=" + cap + ",feeItem=" + feeItem);
        return getRule(pid);
    }

    // ================= 出入记录 =================

    @Transactional(readOnly = true)
    public Map<String, Object> entryPage(Long projectId, String plateNo, String status, int page, int pageSize) {
        StringBuilder sql = new StringBuilder(
                "select e.id, e.project_id, p.name as project_name, e.vehicle_id, e.plate_no, e.vehicle_type, "
                        + "e.space_id, s.code as space_code, e.entry_at, e.exit_at, e.fee_fen, e.status "
                        + "from parking_entry_log e left join project p on p.id = e.project_id "
                        + "left join parking_space s on s.id = e.space_id where 1=1");
        List<Object> args = new ArrayList<>();
        Long scope = dataScopeService.currentProjectScope();
        if (scope != null) {
            sql.append(" and e.project_id = ?");
            args.add(scope);
        } else if (projectId != null) {
            sql.append(" and e.project_id = ?");
            args.add(projectId);
        }
        if (plateNo != null && !plateNo.isBlank()) {
            sql.append(" and e.plate_no like ?");
            args.add("%" + plateNo.trim().toUpperCase() + "%");
        }
        if (status != null && !status.isBlank()) {
            sql.append(" and e.status = ?");
            args.add(status.trim().toUpperCase());
        }
        sql.append(" order by e.id desc");
        return paged(jdbc.queryForList(sql.toString(), args.toArray()), page, pageSize);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> entryDetail(Long id) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select e.id, e.project_id, p.name as project_name, e.vehicle_id, e.plate_no, e.vehicle_type, "
                        + "e.space_id, s.code as space_code, e.entry_at, e.exit_at, e.fee_fen, e.status "
                        + "from parking_entry_log e left join project p on p.id = e.project_id "
                        + "left join parking_space s on s.id = e.space_id where e.id = ?", id);
        if (rows.isEmpty()) {
            throw new BizException(ErrorCode.NOT_FOUND, "出入记录不存在");
        }
        Map<String, Object> row = rows.get(0);
        checkScope(((Number) row.get("project_id")).longValue());
        return row;
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> entry(String plateNo, Long spaceId) {
        String plate = normPlate(plateNo);
        List<Map<String, Object>> vehicles = jdbc.queryForList(
                "select id, plate_no, vehicle_type, project_id, valid_until, status from vehicle where plate_no = ?", plate);
        if (vehicles.isEmpty()) {
            throw new BizException(ErrorCode.NOT_FOUND, "车辆未登记：" + plate);
        }
        Map<String, Object> v = vehicles.get(0);
        Long vehicleId = ((Number) v.get("id")).longValue();
        Long projectId = ((Number) v.get("project_id")).longValue();
        checkScope(projectId);
        if (!"ACTIVE".equals(v.get("status"))) {
            throw new BizException(ErrorCode.BUSINESS_RULE, "车辆已停用，禁止入场");
        }
        String type = String.valueOf(v.get("vehicle_type"));
        // 入场兜底：月租到期立即降级临停
        if ("MONTHLY".equals(type)) {
            LocalDate valid = v.get("valid_until") == null ? null
                    : LocalDate.parse(String.valueOf(v.get("valid_until")).substring(0, 10));
            if (valid == null || valid.isBefore(LocalDate.now())) {
                jdbc.update("update vehicle set vehicle_type = 'TEMP' where id = ?", vehicleId);
                auditLogService.record(ownershipChecker.currentUserId(), "PARKING_DOWNGRADE", "vehicle:" + vehicleId,
                        "plate=" + plate + ",reason=expired_on_entry");
                type = "TEMP";
            }
        }
        if (spaceId != null) {
            List<Long> spaces = jdbc.query(
                    "select project_id from parking_space where id = ?",
                    (rs, i) -> rs.getLong(1), spaceId);
            if (spaces.isEmpty() || !spaces.get(0).equals(projectId)) {
                throw new BizException(ErrorCode.PARAM_INVALID, "车位不存在或不属于该车辆所在小区");
            }
        }
        Integer inParking = jdbc.queryForObject(
                "select count(*) from parking_entry_log where vehicle_id = ? and status = 'IN_PARKING'",
                Integer.class, vehicleId);
        if (inParking != null && inParking > 0) {
            throw new BizException(ErrorCode.STATE_CONFLICT, "该车辆已在场内，请勿重复入场");
        }
        jdbc.update("insert into parking_entry_log (project_id, vehicle_id, plate_no, vehicle_type, space_id, entry_at, status) "
                        + "values (?, ?, ?, ?, ?, now(), 'IN_PARKING')",
                projectId, vehicleId, plate, type, spaceId);
        Long id = jdbc.queryForObject("select last_insert_id()", Long.class);
        auditLogService.record(ownershipChecker.currentUserId(), "PARKING_ENTRY", "parking_entry:" + id,
                "plate=" + plate + ",type=" + type);
        return entryDetail(id);
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> exit(Long entryId) {
        Map<String, Object> e = entryDetail(entryId);
        if (!"IN_PARKING".equals(e.get("status"))) {
            throw new BizException(ErrorCode.STATE_CONFLICT, "该记录已出场");
        }
        Long projectId = ((Number) e.get("project_id")).longValue();
        Object entryAtObj = e.get("entry_at");
        LocalDateTime entryAt = entryAtObj instanceof LocalDateTime ldt ? ldt
                : ((java.sql.Timestamp) entryAtObj).toLocalDateTime();
        LocalDateTime exitAt = LocalDateTime.now();
        String vehicleType = String.valueOf(e.get("vehicle_type"));
        long fee = 0L;
        if ("TEMP".equals(vehicleType)) {
            Map<String, Object> rule = getRule(projectId);
            fee = calcFee(entryAt, exitAt,
                    ((Number) rule.get("free_minutes")).intValue(),
                    ((Number) rule.get("hourly_fee_fen")).longValue(),
                    ((Number) rule.get("daily_cap_fen")).longValue());
        }
        jdbc.update("update parking_entry_log set exit_at = ?, fee_fen = ?, status = 'EXITED' where id = ?",
                exitAt, fee, entryId);
        auditLogService.record(ownershipChecker.currentUserId(), "PARKING_EXIT", "parking_entry:" + entryId,
                "plate=" + e.get("plate_no") + ",fee=" + fee);
        return entryDetail(entryId);
    }

    /** 临停计费：免费时长 -> 按小时向上取整，受日封顶约束。 */
    public long calcFee(LocalDateTime entryAt, LocalDateTime exitAt, int freeMinutes, long hourlyFeeFen, long dailyCapFen) {
        long minutes = Duration.between(entryAt, exitAt).toMinutes();
        if (minutes <= freeMinutes) {
            return 0L;
        }
        long chargeable = minutes - freeMinutes;
        long hours = (chargeable + 59) / 60;
        long fee = hours * hourlyFeeFen;
        if (dailyCapFen > 0) {
            long days = (chargeable + 1439) / 1440;
            fee = Math.min(fee, days * dailyCapFen);
        }
        return fee;
    }

    // ================= 工具 =================

    private Long resolveVehicleProject(Long projectId, Long spaceId, Long houseId) {
        Long pid = projectId;
        if (pid == null && spaceId != null) {
            List<Long> rows = jdbc.query("select project_id from parking_space where id = ?",
                    (rs, i) -> rs.getLong(1), spaceId);
            if (!rows.isEmpty()) {
                pid = rows.get(0);
            }
        }
        if (pid == null && houseId != null) {
            List<Long> rows = jdbc.query(
                    "select project_id from house where id = ?",
                    (rs, i) -> {
                        long x = rs.getLong(1);
                        return rs.wasNull() ? null : x;
                    }, houseId);
            if (!rows.isEmpty()) {
                pid = rows.get(0);
            }
        }
        Long scoped = dataScopeService.resolveProjectFilter(pid);
        if (scoped == null) {
            throw new BizException(ErrorCode.PARAM_REQUIRED, "请选择所属小区");
        }
        validateProject(scoped);
        return scoped;
    }

    private Long resolveProject(Long projectId) {
        Long pid = dataScopeService.resolveProjectFilter(projectId);
        if (pid == null) {
            throw new BizException(ErrorCode.PARAM_REQUIRED, "请选择所属小区");
        }
        validateProject(pid);
        return pid;
    }

    private void validateTarget(Long spaceId, Long houseId, Long projectId) {
        if (spaceId == null && houseId == null) {
            throw new BizException(ErrorCode.PARAM_REQUIRED, "必须绑定车位或房屋");
        }
        if (spaceId != null) {
            Integer exists = jdbc.queryForObject(
                    "select count(*) from parking_space where id = ? and project_id = ?", Integer.class, spaceId, projectId);
            if (exists == null || exists == 0) {
                throw new BizException(ErrorCode.PARAM_INVALID, "车位不存在或不属于所选小区");
            }
        }
        if (houseId != null) {
            Integer exists = jdbc.queryForObject(
                    "select count(*) from house where id = ? and project_id = ?", Integer.class, houseId, projectId);
            if (exists == null || exists == 0) {
                throw new BizException(ErrorCode.PARAM_INVALID, "房屋不存在或不属于所选小区");
            }
        }
    }

    private void validateProject(Long projectId) {
        Integer exists = jdbc.queryForObject(
                "select count(*) from project where id = ? and deleted = 0", Integer.class, projectId);
        if (exists == null || exists == 0) {
            throw new BizException(ErrorCode.NOT_FOUND, "小区不存在");
        }
    }

    private void validateHouse(Long houseId, Long projectId) {
        if (houseId == null) {
            return;
        }
        Integer exists = jdbc.queryForObject(
                "select count(*) from house where id = ? and project_id = ?", Integer.class, houseId, projectId);
        if (exists == null || exists == 0) {
            throw new BizException(ErrorCode.PARAM_INVALID, "房屋不存在或不属于所选小区");
        }
    }

    private void checkScope(Long projectId) {
        Long scope = dataScopeService.currentProjectScope();
        if (scope != null && !scope.equals(projectId)) {
            throw new BizException(ErrorCode.FORBIDDEN, "无权操作其它小区的停车数据");
        }
    }

    private String normPlate(String plateNo) {
        String p = plateNo == null ? "" : plateNo.trim().toUpperCase();
        if (p.isEmpty() || !p.matches(PLATE_PATTERN)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "车牌号格式不正确：" + plateNo);
        }
        return p;
    }

    private String normSpaceType(String v) {
        String s = v == null ? "" : v.trim().toUpperCase();
        if (!SPACE_TYPES.contains(s)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "车位类型不合法：" + v);
        }
        return s;
    }

    private String normSpaceStatus(String v) {
        String s = v == null ? "" : v.trim().toUpperCase();
        if (!SPACE_STATUSES.contains(s)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "车位状态不合法：" + v);
        }
        return s;
    }

    private String normVehicleType(String v) {
        String s = v == null ? "" : v.trim().toUpperCase();
        if (!VEHICLE_TYPES.contains(s)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "车辆类型不合法：" + v);
        }
        return s;
    }

    private String normVehicleStatus(String v) {
        String s = v == null ? "" : v.trim().toUpperCase();
        if (!VEHICLE_STATUSES.contains(s)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "车辆状态不合法：" + v);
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

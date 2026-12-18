package com.pms.service;

import com.pms.common.BizException;
import com.pms.common.ErrorCode;
import com.pms.security.DataScopeService;
import com.pms.security.OwnershipChecker;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 基础数据：房屋、住户关系、费用项。 */
@Service
public class BasicDataService {

    private final JdbcTemplate jdbc;
    private final OwnershipChecker ownershipChecker;
    private final AuditLogService auditLogService;
    private final DataScopeService dataScopeService;

    public BasicDataService(JdbcTemplate jdbc, OwnershipChecker ownershipChecker, AuditLogService auditLogService,
                            DataScopeService dataScopeService) {
        this.jdbc = jdbc;
        this.ownershipChecker = ownershipChecker;
        this.auditLogService = auditLogService;
        this.dataScopeService = dataScopeService;
    }

    // ---------------- 房屋 ----------------

    @Transactional(readOnly = true)
    public Map<String, Object> houses(int page, int pageSize, String keyword, String status) {
        int p = page < 1 ? 1 : page;
        int size = pageSize < 1 ? 20 : Math.min(pageSize, 50);
        String kw = (keyword == null || keyword.isBlank()) ? null : keyword;
        String st = (status == null || status.isBlank()) ? null : status;

        StringBuilder sql = new StringBuilder("select id, building_no, unit_no, room_no, area, status, created_at from house where 1=1");
        List<Object> args = new java.util.ArrayList<>();
        if (kw != null) {
            sql.append(" and (building_no like ? or room_no like ?)");
            args.add("%" + kw + "%");
            args.add("%" + kw + "%");
        }
        if (st != null) {
            sql.append(" and status = ?");
            args.add(st);
        }
        Long scope = dataScopeService.currentProjectScope();
        if (scope != null) {
            sql.append(" and project_id = ?");
            args.add(scope);
        }
        List<Map<String, Object>> all = jdbc.queryForList(sql.toString(), args.toArray());
        int from = Math.min((p - 1) * size, all.size());
        int to = Math.min(from + size, all.size());
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("list", all.subList(from, to));
        result.put("total", all.size());
        return result;
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> createHouse(String buildingNo, String unitNo, String roomNo, BigDecimal area, Long projectId) {
        if (buildingNo == null || buildingNo.isBlank() || roomNo == null || roomNo.isBlank()) {
            throw new BizException(ErrorCode.PARAM_REQUIRED, "楼栋号与房号不能为空");
        }
        if (area == null || area.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BizException(ErrorCode.PARAM_INVALID, "面积必须大于 0");
        }
        Integer exists = jdbc.queryForObject(
                "select count(*) from house where building_no = ? and unit_no = ? and room_no = ?",
                Integer.class, buildingNo, unitNo == null ? "" : unitNo, roomNo);
        if (exists != null && exists > 0) {
            throw new BizException(ErrorCode.STATE_CONFLICT, "该房屋已存在");
        }
        // 未指定小区时默认归入第一个启用中的小区
        Long project = projectId;
        if (project == null) {
            var rows = jdbc.queryForList("select id from project where deleted = 0 order by id limit 1", Long.class);
            project = rows.isEmpty() ? null : rows.get(0);
        }
        jdbc.update("insert into house (project_id, building_no, unit_no, room_no, area, status) values (?, ?, ?, ?, ?, 'OCCUPIED')",
                project, buildingNo, unitNo == null ? "" : unitNo, roomNo, area);
        Long id = jdbc.queryForObject("select last_insert_id()", Long.class);
        auditLogService.record(ownershipChecker.currentUserId(), "HOUSE_CREATE", "house:" + id, buildingNo + "-" + roomNo);
        return Map.of("id", id);
    }

    // ---------------- 住户关系 ----------------

    @Transactional(readOnly = true)
    public List<Map<String, Object>> residents(Long houseId) {
        return jdbc.queryForList(
                "select r.id, r.user_id, r.role, r.status, r.start_date, r.end_date, u.real_name, u.phone "
                        + "from resident r left join sys_user u on u.id = r.user_id "
                        + "where r.house_id = ? order by r.id", houseId);
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> bindResident(Long houseId, Long userId, String role) {
        String r = (role == null || role.isBlank()) ? "OWNER" : role.toUpperCase();
        if (!List.of("OWNER", "FAMILY", "TENANT").contains(r)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "角色只能是 OWNER / FAMILY / TENANT");
        }
        Integer houseExists = jdbc.queryForObject("select count(*) from house where id = ?", Integer.class, houseId);
        if (houseExists == null || houseExists == 0) {
            throw new BizException(ErrorCode.NOT_FOUND, "房屋不存在");
        }
        Integer userExists = jdbc.queryForObject("select count(*) from sys_user where id = ?", Integer.class, userId);
        if (userExists == null || userExists == 0) {
            throw new BizException(ErrorCode.NOT_FOUND, "用户不存在");
        }
        Integer dup = jdbc.queryForObject(
                "select count(*) from resident where house_id = ? and user_id = ? and status = 'ACTIVE'",
                Integer.class, houseId, userId);
        if (dup != null && dup > 0) {
            throw new BizException(ErrorCode.STATE_CONFLICT, "该用户已绑定此房屋");
        }
        try {
            jdbc.update("insert into resident (house_id, user_id, role, status, start_date) values (?, ?, ?, 'ACTIVE', current_date)",
                    houseId, userId, r);
        } catch (org.springframework.dao.DataIntegrityViolationException ex) {
            throw new BizException(ErrorCode.STATE_CONFLICT, "该房屋已有活跃业主，请先解绑");
        }
        Long id = jdbc.queryForObject("select last_insert_id()", Long.class);
        auditLogService.record(ownershipChecker.currentUserId(), "RESIDENT_BIND", "resident:" + id, "house=" + houseId + ",user=" + userId);
        return Map.of("id", id);
    }

    @Transactional(rollbackFor = Exception.class)
    public void unbindResident(Long houseId, Long residentId) {
        int affected = jdbc.update(
                "update resident set status = 'MOVED_OUT', end_date = current_date where id = ? and house_id = ?",
                residentId, houseId);
        if (affected == 0) {
            throw new BizException(ErrorCode.NOT_FOUND, "住户关系不存在");
        }
        auditLogService.record(ownershipChecker.currentUserId(), "RESIDENT_UNBIND", "resident:" + residentId, "house=" + houseId);
    }

    // ---------------- 费用项 ----------------

    @Transactional(readOnly = true)
    public List<Map<String, Object>> feeItems() {
        return jdbc.queryForList("select id, name, charge_type, unit_price_fen, enabled from fee_item order by id");
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> createFeeItem(String name, String chargeType, Long unitPriceFen) {
        if (name == null || name.isBlank()) {
            throw new BizException(ErrorCode.PARAM_REQUIRED, "费用项名称不能为空");
        }
        if (unitPriceFen == null || unitPriceFen <= 0) {
            throw new BizException(ErrorCode.PARAM_INVALID, "单价必须大于 0（单位：分）");
        }
        String type = (chargeType == null || chargeType.isBlank()) ? "AREA" : chargeType.toUpperCase();
        if (!List.of("AREA", "FIXED", "METER").contains(type)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "计费方式只能是 AREA / FIXED / METER");
        }
        jdbc.update("insert into fee_item (name, charge_type, unit_price_fen, enabled) values (?, ?, ?, 1)",
                name, type, unitPriceFen);
        Long id = jdbc.queryForObject("select last_insert_id()", Long.class);
        auditLogService.record(ownershipChecker.currentUserId(), "FEE_ITEM_CREATE", "fee_item:" + id, name);
        return Map.of("id", id);
    }
}
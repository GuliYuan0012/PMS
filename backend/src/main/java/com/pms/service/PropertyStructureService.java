package com.pms.service;

import com.pms.audit.Audit;
import com.pms.common.BizException;
import com.pms.common.ErrorCode;
import com.pms.dto.response.PropertyTreeResponse;
import com.pms.dto.response.PropertyTreeResponse.BuildingNode;
import com.pms.dto.response.PropertyTreeResponse.RoomNode;
import com.pms.dto.response.PropertyTreeResponse.UnitNode;
import com.pms.security.DataScopeService;
import com.pms.security.OwnershipChecker;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 房产层级：小区 → 楼栋 → 单元 → 房间（house）。 */
@Service
public class PropertyStructureService {

    private static final Set<String> ROOM_TYPES = Set.of("RESIDENTIAL", "SHOP", "PARKING");
    private static final Set<String> ROOM_STATUS = Set.of("VACANT", "OCCUPIED", "SOLD_UNOCCUPIED");
    private static final Set<String> UNPAID_BILL_STATUS = Set.of(
            "PENDING", "PARTIAL", "OVERDUE", "DISPUTED", "DRAFT");

    private final JdbcTemplate jdbc;
    private final OwnershipChecker ownershipChecker;
    private final AuditLogService auditLogService;
    private final DataScopeService dataScopeService;

    public PropertyStructureService(JdbcTemplate jdbc, OwnershipChecker ownershipChecker,
                                    AuditLogService auditLogService, DataScopeService dataScopeService) {
        this.jdbc = jdbc;
        this.ownershipChecker = ownershipChecker;
        this.auditLogService = auditLogService;
        this.dataScopeService = dataScopeService;
    }

    // ---------------- 树形查询 ----------------

    /** 按小区返回完整层级；projectId 为空时返回全部小区。 */
    @Transactional(readOnly = true)
    public List<PropertyTreeResponse> tree(Long projectId) {
        projectId = dataScopeService.resolveProjectFilter(projectId);
        List<Map<String, Object>> projects = projectId == null
                ? jdbc.queryForList("select id, name, address, status from project where deleted = 0 order by id")
                : jdbc.queryForList("select id, name, address, status from project where id = ? and deleted = 0", projectId);
        if (projects.isEmpty()) {
            return List.of();
        }

        List<Map<String, Object>> buildings = jdbc.queryForList(
                "select id, project_id, name, floor_count, unit_count from building order by project_id, id");
        List<Map<String, Object>> units = jdbc.queryForList(
                "select id, building_id, name from unit order by building_id, id");
        List<Map<String, Object>> rooms = jdbc.queryForList(
                "select id, unit_id, room_no, area, layout, room_type, status from house "
                        + "where unit_id is not null order by unit_id, room_no");

        Map<Long, List<RoomNode>> roomsByUnit = new HashMap<>();
        for (Map<String, Object> r : rooms) {
            Long unitId = ((Number) r.get("unit_id")).longValue();
            roomsByUnit.computeIfAbsent(unitId, k -> new ArrayList<>()).add(new RoomNode(
                    ((Number) r.get("id")).longValue(),
                    (String) r.get("room_no"),
                    (BigDecimal) r.get("area"),
                    (String) r.get("layout"),
                    (String) r.get("room_type"),
                    (String) r.get("status")));
        }

        Map<Long, List<UnitNode>> unitsByBuilding = new HashMap<>();
        for (Map<String, Object> u : units) {
            Long buildingId = ((Number) u.get("building_id")).longValue();
            Long unitId = ((Number) u.get("id")).longValue();
            unitsByBuilding.computeIfAbsent(buildingId, k -> new ArrayList<>()).add(new UnitNode(
                    unitId, (String) u.get("name"), roomsByUnit.getOrDefault(unitId, List.of())));
        }

        Map<Long, List<BuildingNode>> buildingsByProject = new HashMap<>();
        for (Map<String, Object> b : buildings) {
            Long projectIdOf = ((Number) b.get("project_id")).longValue();
            Long buildingId = ((Number) b.get("id")).longValue();
            buildingsByProject.computeIfAbsent(projectIdOf, k -> new ArrayList<>()).add(new BuildingNode(
                    buildingId, (String) b.get("name"),
                    ((Number) b.get("floor_count")).intValue(),
                    ((Number) b.get("unit_count")).intValue(),
                    unitsByBuilding.getOrDefault(buildingId, List.of())));
        }

        List<PropertyTreeResponse> result = new ArrayList<>();
        for (Map<String, Object> p : projects) {
            Long pid = ((Number) p.get("id")).longValue();
            result.add(new PropertyTreeResponse(pid, (String) p.get("name"), (String) p.get("address"),
                    (String) p.get("status"), buildingsByProject.getOrDefault(pid, List.of())));
        }
        return result;
    }

    /** 房产写操作统一小区隔离校验（与 DataScopeService 公共层一致）。 */
    private void checkProjectScope(Long projectId) {
        if (projectId != null && !dataScopeService.isWithinScope(projectId)) {
            throw new BizException(ErrorCode.FORBIDDEN, "无权操作其它小区的房产数据");
        }
    }

    // ---------------- 楼栋 ----------------

    @Transactional(rollbackFor = Exception.class)
    @Audit(module = "property", action = "BUILDING_CREATE", target = "building")
    public BuildingNode createBuilding(Long projectId, String name, Integer floorCount, Integer unitCount) {
        if (projectId == null || name == null || name.isBlank()) {
            throw new BizException(ErrorCode.PARAM_REQUIRED, "所属小区与楼栋名称不能为空");
        }
        Integer projectExists = jdbc.queryForObject(
                "select count(*) from project where id = ? and deleted = 0", Integer.class, projectId);
        if (projectExists == null || projectExists == 0) {
            throw new BizException(ErrorCode.NOT_FOUND, "小区不存在");
        }
        checkProjectScope(projectId);
        Integer dup = jdbc.queryForObject(
                "select count(*) from building where project_id = ? and name = ?", Integer.class, projectId, name.trim());
        if (dup != null && dup > 0) {
            throw new BizException(ErrorCode.STATE_CONFLICT, "该小区下已存在同名楼栋");
        }
        int floors = floorCount == null ? 0 : floorCount;
        int units = unitCount == null ? 1 : unitCount;
        if (floors < 0 || units < 0) {
            throw new BizException(ErrorCode.PARAM_INVALID, "楼层数与单元数不能为负");
        }
        jdbc.update("insert into building (project_id, name, floor_count, unit_count) values (?, ?, ?, ?)",
                projectId, name.trim(), floors, units);
        Long buildingId = jdbc.queryForObject("select last_insert_id()", Long.class);
        List<UnitNode> unitNodes = createUnits(buildingId, 1, units);
        return new BuildingNode(buildingId, name.trim(), floors, units, unitNodes);
    }

    @Transactional(rollbackFor = Exception.class)
    @Audit(module = "property", action = "BUILDING_UPDATE", target = "building")
    public BuildingNode updateBuilding(Long id, String name, Integer floorCount, Integer unitCount) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select project_id, name, floor_count, unit_count from building where id = ?", id);
        if (rows.isEmpty()) {
            throw new BizException(ErrorCode.NOT_FOUND, "楼栋不存在");
        }
        Long projectId = ((Number) rows.get(0).get("project_id")).longValue();
        checkProjectScope(projectId);
        String newName = (name == null || name.isBlank()) ? (String) rows.get(0).get("name") : name.trim();
        Integer dup = jdbc.queryForObject(
                "select count(*) from building where project_id = ? and name = ? and id <> ?",
                Integer.class, projectId, newName, id);
        if (dup != null && dup > 0) {
            throw new BizException(ErrorCode.STATE_CONFLICT, "该小区下已存在同名楼栋");
        }
        int floors = floorCount == null ? ((Number) rows.get(0).get("floor_count")).intValue() : floorCount;
        int oldUnits = ((Number) rows.get(0).get("unit_count")).intValue();
        int units = unitCount == null ? oldUnits : unitCount;
        if (units < oldUnits) {
            Integer roomCount = jdbc.queryForObject(
                    "select count(*) from house h join unit u on u.id = h.unit_id "
                            + "where u.building_id = ? and CAST(u.name AS UNSIGNED) > ?", Integer.class, id, units);
            if (roomCount != null && roomCount > 0) {
                throw new BizException(ErrorCode.BUSINESS_RULE, "待删除单元下仍有房间，不能减少单元数");
            }
            jdbc.update("delete from unit where building_id = ? and CAST(name AS UNSIGNED) > ?", id, units);
        } else if (units > oldUnits) {
            createUnits(id, oldUnits + 1, units);
        }
        jdbc.update("update building set name = ?, floor_count = ?, unit_count = ? where id = ?",
                newName, floors, units, id);
        jdbc.update("update house h join unit u on u.id = h.unit_id set h.building_no = ? "
                + "where u.building_id = ?", newName, id);
        return new BuildingNode(id, newName, floors, units, List.of());
    }

    @Transactional(rollbackFor = Exception.class)
    @Audit(module = "property", action = "BUILDING_DELETE", target = "building")
    public void deleteBuilding(Long id) {
        List<Map<String, Object>> buildingRows = jdbc.queryForList(
                "select project_id from building where id = ?", id);
        if (buildingRows.isEmpty()) {
            throw new BizException(ErrorCode.NOT_FOUND, "楼栋不存在");
        }
        checkProjectScope(((Number) buildingRows.get(0).get("project_id")).longValue());
        Integer roomCount = jdbc.queryForObject(
                "select count(*) from house h join unit u on u.id = h.unit_id where u.building_id = ?",
                Integer.class, id);
        if (roomCount != null && roomCount > 0) {
            throw new BizException(ErrorCode.BUSINESS_RULE, "该楼栋下仍有 " + roomCount + " 个房间，禁止删除");
        }
        jdbc.update("delete from unit where building_id = ?", id);
        jdbc.update("delete from building where id = ?", id);
    }

    /** 新增单元（名称在楼栋内唯一）。 */
    @Transactional(rollbackFor = Exception.class)
    @Audit(module = "property", action = "UNIT_CREATE", target = "unit")
    public UnitNode createUnit(Long buildingId, String name) {
        if (buildingId == null || name == null || name.isBlank()) {
            throw new BizException(ErrorCode.PARAM_REQUIRED, "所属楼栋与单元名称不能为空");
        }
        Integer buildingExists = jdbc.queryForObject(
                "select count(*) from building where id = ?", Integer.class, buildingId);
        if (buildingExists == null || buildingExists == 0) {
            throw new BizException(ErrorCode.NOT_FOUND, "楼栋不存在");
        }
        checkProjectScope(jdbc.queryForObject("select project_id from building where id = ?", Long.class, buildingId));
        Integer dup = jdbc.queryForObject(
                "select count(*) from unit where building_id = ? and name = ?",
                Integer.class, buildingId, name.trim());
        if (dup != null && dup > 0) {
            throw new BizException(ErrorCode.STATE_CONFLICT, "该楼栋下已存在同名单元");
        }
        jdbc.update("insert into unit (building_id, name) values (?, ?)", buildingId, name.trim());
        Long id = jdbc.queryForObject("select last_insert_id()", Long.class);
        jdbc.update("update building set unit_count = (select count(*) from unit where building_id = ?) where id = ?",
                buildingId, buildingId);
        return new UnitNode(id, name.trim(), List.of());
    }

    /** 删除单元：仍有房间时拒绝。 */
    @Transactional(rollbackFor = Exception.class)
    @Audit(module = "property", action = "UNIT_DELETE", target = "unit")
    public void deleteUnit(Long id) {
        Integer exists = jdbc.queryForObject("select count(*) from unit where id = ?", Integer.class, id);
        if (exists == null || exists == 0) {
            throw new BizException(ErrorCode.NOT_FOUND, "单元不存在");
        }
        Integer rooms = jdbc.queryForObject(
                "select count(*) from house where unit_id = ?", Integer.class, id);
        if (rooms != null && rooms > 0) {
            throw new BizException(ErrorCode.BUSINESS_RULE, "该单元下仍有 " + rooms + " 个房间，禁止删除");
        }
        Long buildingId = jdbc.queryForObject(
                "select building_id from unit where id = ?", Long.class, id);
        checkProjectScope(jdbc.queryForObject(
                "select project_id from building where id = ?", Long.class, buildingId));
        jdbc.update("delete from unit where id = ?", id);
        jdbc.update("update building set unit_count = (select count(*) from unit where building_id = ?) where id = ?",
                buildingId, buildingId);
    }

    /** 单元下的房间分页列表。 */
    @Transactional(readOnly = true)
    public Map<String, Object> rooms(Long unitId, int page, int pageSize) {
        int p = page < 1 ? 1 : page;
        int size = pageSize < 1 ? 10 : Math.min(pageSize, 50);
        Integer total = jdbc.queryForObject(
                "select count(*) from house where unit_id = ?", Integer.class, unitId);
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select id, room_no, area, layout, room_type, status from house where unit_id = ? "
                        + "order by room_no limit ? offset ?", unitId, size, (p - 1) * size);
        List<Map<String, Object>> list = new ArrayList<>();
        for (Map<String, Object> r : rows) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("roomId", ((Number) r.get("id")).longValue());
            item.put("roomNo", r.get("room_no"));
            item.put("area", r.get("area"));
            item.put("layout", r.get("layout"));
            item.put("roomType", r.get("room_type"));
            item.put("status", r.get("status"));
            list.add(item);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("list", list);
        result.put("total", total == null ? 0 : total);
        result.put("page", p);
        result.put("pageSize", size);
        return result;
    }

    private List<UnitNode> createUnits(Long buildingId, int from, int to) {
        List<UnitNode> nodes = new ArrayList<>();
        for (int i = from; i <= to; i++) {
            String name = i + "单元";
            jdbc.update("insert ignore into unit (building_id, name) values (?, ?)", buildingId, name);
            Long unitId = jdbc.queryForObject(
                    "select id from unit where building_id = ? and name = ?", Long.class, buildingId, name);
            nodes.add(new UnitNode(unitId, name, List.of()));
        }
        return nodes;
    }

    // ---------------- 房间 ----------------

    @Transactional(rollbackFor = Exception.class)
    @Audit(module = "property", action = "ROOM_CREATE", target = "house")
    public RoomNode createRoom(Long unitId, String roomNo, BigDecimal area, String layout,
                               String roomType, String status) {
        if (unitId == null || roomNo == null || roomNo.isBlank()) {
            throw new BizException(ErrorCode.PARAM_REQUIRED, "所属单元与房间号不能为空");
        }
        if (area == null || area.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BizException(ErrorCode.PARAM_INVALID, "建筑面积必须大于 0");
        }
        Map<String, Object> unit = unitInfo(unitId);
        checkProjectScope(((Number) unit.get("project_id")).longValue());
        String type = (roomType == null || roomType.isBlank()) ? "RESIDENTIAL" : roomType;
        if (!ROOM_TYPES.contains(type)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "房屋类型只能是 RESIDENTIAL / SHOP / PARKING");
        }
        String st = (status == null || status.isBlank()) ? "VACANT" : status;
        if (!ROOM_STATUS.contains(st)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "状态只能是 VACANT / OCCUPIED / SOLD_UNOCCUPIED");
        }
        Integer dup = jdbc.queryForObject(
                "select count(*) from house where unit_id = ? and room_no = ?", Integer.class, unitId, roomNo.trim());
        if (dup != null && dup > 0) {
            throw new BizException(ErrorCode.STATE_CONFLICT, "同一单元下房间号已存在：" + roomNo.trim());
        }
        Long projectId = ((Number) unit.get("project_id")).longValue();
        String buildingName = (String) unit.get("building_name");
        String unitName = (String) unit.get("unit_name");
        jdbc.update("insert into house (project_id, unit_id, building_no, unit_no, room_no, area, room_type, layout, status) "
                        + "values (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                projectId, unitId, buildingName, unitName, roomNo.trim(), area, type,
                (layout == null || layout.isBlank()) ? null : layout.trim(), st);
        Long id = jdbc.queryForObject("select last_insert_id()", Long.class);
        return new RoomNode(id, roomNo.trim(), area, layout, type, st);
    }

    @Transactional(rollbackFor = Exception.class)
    @Audit(module = "property", action = "ROOM_UPDATE", target = "house")
    public RoomNode updateRoom(Long id, String roomNo, BigDecimal area, String layout,
                               String roomType, String status) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select unit_id, room_no, area, layout, room_type, status from house where id = ?", id);
        if (rows.isEmpty()) {
            throw new BizException(ErrorCode.NOT_FOUND, "房间不存在");
        }
        Map<String, Object> row = rows.get(0);
        Long unitId = row.get("unit_id") == null ? null : ((Number) row.get("unit_id")).longValue();
        if (unitId != null) {
            checkProjectScope(jdbc.queryForObject(
                    "select b.project_id from unit u join building b on b.id = u.building_id where u.id = ?",
                    Long.class, unitId));
        }
        String newNo = (roomNo == null || roomNo.isBlank()) ? (String) row.get("room_no") : roomNo.trim();
        String type = (roomType == null || roomType.isBlank()) ? (String) row.get("room_type") : roomType;
        String st = (status == null || status.isBlank()) ? (String) row.get("status") : status;
        if (!ROOM_TYPES.contains(type)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "房屋类型只能是 RESIDENTIAL / SHOP / PARKING");
        }
        if (!ROOM_STATUS.contains(st) && !"NORMAL".equals(st)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "状态只能是 VACANT / OCCUPIED / SOLD_UNOCCUPIED");
        }
        if (unitId != null) {
            Integer dup = jdbc.queryForObject(
                    "select count(*) from house where unit_id = ? and room_no = ? and id <> ?",
                    Integer.class, unitId, newNo, id);
            if (dup != null && dup > 0) {
                throw new BizException(ErrorCode.STATE_CONFLICT, "同一单元下房间号已存在：" + newNo);
            }
        }
        BigDecimal newArea = area == null ? (BigDecimal) row.get("area") : area;
        if (newArea.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BizException(ErrorCode.PARAM_INVALID, "建筑面积必须大于 0");
        }
        jdbc.update("update house set room_no = ?, area = ?, room_type = ?, layout = ?, status = ? where id = ?",
                newNo, newArea, type, layout == null ? row.get("layout") : layout, st, id);
        return new RoomNode(id, newNo, newArea, layout, type, st);
    }

    /** 删除房间前校验：是否有业主绑定 / 是否有未结清账单。 */
    @Transactional(rollbackFor = Exception.class)
    @Audit(module = "property", action = "ROOM_DELETE", target = "house")
    public void deleteRoom(Long id) {
        Integer exists = jdbc.queryForObject("select count(*) from house where id = ?", Integer.class, id);
        if (exists == null || exists == 0) {
            throw new BizException(ErrorCode.NOT_FOUND, "房间不存在");
        }
        checkProjectScope(jdbc.queryForObject(
                "select b.project_id from house h join unit u on u.id = h.unit_id "
                        + "join building b on b.id = u.building_id where h.id = ?", Long.class, id));
        Integer owners = jdbc.queryForObject(
                "select count(*) from resident where house_id = ? and status = 'ACTIVE'", Integer.class, id);
        if (owners != null && owners > 0) {
            throw new BizException(ErrorCode.BUSINESS_RULE, "该房间已绑定业主/住户，禁止删除，请先解绑");
        }
        String placeholders = String.join(",", UNPAID_BILL_STATUS.stream().map(s -> "?").toList());
        Object[] args = new Object[UNPAID_BILL_STATUS.size() + 1];
        args[0] = id;
        int i = 1;
        for (String s : UNPAID_BILL_STATUS) {
            args[i++] = s;
        }
        Integer unpaid = jdbc.queryForObject(
                "select count(*) from bill where house_id = ? and status in (" + placeholders + ")",
                Integer.class, args);
        if (unpaid != null && unpaid > 0) {
            throw new BizException(ErrorCode.BUSINESS_RULE, "该房间存在 " + unpaid + " 张未结清账单，禁止删除");
        }
        jdbc.update("delete from house where id = ?", id);
    }

    private Map<String, Object> unitInfo(Long unitId) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select u.id, u.name as unit_name, b.name as building_name, b.project_id "
                        + "from unit u join building b on b.id = u.building_id where u.id = ?", unitId);
        if (rows.isEmpty()) {
            throw new BizException(ErrorCode.NOT_FOUND, "单元不存在");
        }
        return rows.get(0);
    }
}
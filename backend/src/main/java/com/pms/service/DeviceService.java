package com.pms.service;

import com.pms.common.BizException;
import com.pms.common.ErrorCode;
import com.pms.entity.Device;
import com.pms.repository.DeviceRepository;
import com.pms.security.DataScopeService;
import com.pms.security.OwnershipChecker;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 设备台账：CRUD、按类型/小区/状态筛选、保修到期提醒、删除前校验巡检单、状态变更审计。 */
@Service
public class DeviceService {

    public static final Set<String> TYPES = Set.of("ELEVATOR", "FIRE", "PUMP", "ACCESS", "SURVEILLANCE");
    public static final Set<String> STATUSES = Set.of("NORMAL", "REPAIRING", "DISABLED", "SCRAPPED");

    private final DeviceRepository deviceRepository;
    private final JdbcTemplate jdbc;
    private final DataScopeService dataScopeService;
    private final OwnershipChecker ownershipChecker;
    private final AuditLogService auditLogService;

    public DeviceService(DeviceRepository deviceRepository, JdbcTemplate jdbc,
                         DataScopeService dataScopeService, OwnershipChecker ownershipChecker,
                         AuditLogService auditLogService) {
        this.deviceRepository = deviceRepository;
        this.jdbc = jdbc;
        this.dataScopeService = dataScopeService;
        this.ownershipChecker = ownershipChecker;
        this.auditLogService = auditLogService;
    }

    // ---------------- 查询 ----------------

    @Transactional(readOnly = true)
    public Map<String, Object> page(Long projectId, String deviceType, String status, String keyword,
                                    Boolean warrantyExpiring, int page, int pageSize) {
        int p = page < 1 ? 1 : page;
        int size = pageSize < 1 ? 10 : Math.min(pageSize, 50);
        StringBuilder sql = new StringBuilder(
                "select d.id, d.name, d.device_type, d.project_id, p.name as project_name, d.building_id, "
                        + "b.name as building_name, d.location, d.brand_model, d.install_date, d.warranty_until, "
                        + "d.status, d.owner_name, d.created_at, d.updated_at "
                        + "from device d left join project p on p.id = d.project_id "
                        + "left join building b on b.id = d.building_id where 1=1");
        List<Object> args = new ArrayList<>();
        Long scope = dataScopeService.currentProjectScope();
        if (scope != null) {
            sql.append(" and d.project_id = ?");
            args.add(scope);
        } else if (projectId != null) {
            sql.append(" and d.project_id = ?");
            args.add(projectId);
        }
        if (deviceType != null && !deviceType.isBlank()) {
            sql.append(" and d.device_type = ?");
            args.add(deviceType.trim());
        }
        if (status != null && !status.isBlank()) {
            sql.append(" and d.status = ?");
            args.add(status.trim());
        }
        if (keyword != null && !keyword.isBlank()) {
            sql.append(" and (d.name like ? or d.location like ? or d.brand_model like ? or d.owner_name like ?)");
            String kw = "%" + keyword.trim() + "%";
            args.add(kw);
            args.add(kw);
            args.add(kw);
            args.add(kw);
        }
        if (Boolean.TRUE.equals(warrantyExpiring)) {
            sql.append(" and d.warranty_until between curdate() and date_add(curdate(), interval 30 day)");
        }
        sql.append(" order by d.id desc");
        List<Map<String, Object>> all = jdbc.queryForList(sql.toString(), args.toArray());
        int from = Math.min((p - 1) * size, all.size());
        int to = Math.min(from + size, all.size());
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("list", all.subList(from, to));
        result.put("total", all.size());
        return result;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> detail(Long id) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select d.id, d.name, d.device_type, d.project_id, p.name as project_name, d.building_id, "
                        + "b.name as building_name, d.location, d.brand_model, d.install_date, d.warranty_until, "
                        + "d.status, d.owner_name, d.created_at, d.updated_at "
                        + "from device d left join project p on p.id = d.project_id "
                        + "left join building b on b.id = d.building_id where d.id = ?", id);
        if (rows.isEmpty()) {
            throw new BizException(ErrorCode.NOT_FOUND, "设备不存在");
        }
        Map<String, Object> row = rows.get(0);
        checkScope(((Number) row.get("project_id")).longValue());
        return row;
    }

    /** 保修到期提醒（默认 30 天内到期）。 */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> warrantyExpiring(Long projectId, Integer days) {
        int d = days == null || days < 1 ? 30 : Math.min(days, 365);
        StringBuilder sql = new StringBuilder(
                "select d.id, d.name, d.device_type, d.project_id, p.name as project_name, "
                        + "b.name as building_name, d.location, d.warranty_until, d.status, d.owner_name "
                        + "from device d left join project p on p.id = d.project_id "
                        + "left join building b on b.id = d.building_id "
                        + "where d.status <> 'SCRAPPED' and d.warranty_until between curdate() and date_add(curdate(), interval ? day)");
        List<Object> args = new ArrayList<>();
        args.add(d);
        Long scope = dataScopeService.currentProjectScope();
        if (scope != null) {
            sql.append(" and d.project_id = ?");
            args.add(scope);
        } else if (projectId != null) {
            sql.append(" and d.project_id = ?");
            args.add(projectId);
        }
        sql.append(" order by d.warranty_until asc");
        return jdbc.queryForList(sql.toString(), args.toArray());
    }

    // ---------------- 写操作 ----------------

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> create(String name, String deviceType, Long projectId, Long buildingId,
                                      String location, String brandModel, LocalDate installDate,
                                      LocalDate warrantyUntil, String ownerName) {
        String n = require(name, "设备名称不能为空");
        String type = normType(deviceType);
        Long pid = dataScopeService.resolveProjectFilter(projectId);
        if (pid == null) {
            throw new BizException(ErrorCode.PARAM_REQUIRED, "请选择所属小区");
        }
        validateProject(pid);
        validateBuilding(buildingId, pid);
        validateDates(installDate, warrantyUntil);

        Device device = new Device();
        device.setName(n);
        device.setDeviceType(type);
        device.setProjectId(pid);
        device.setBuildingId(buildingId);
        device.setLocation(blankToNull(location));
        device.setBrandModel(blankToNull(brandModel));
        device.setInstallDate(installDate);
        device.setWarrantyUntil(warrantyUntil);
        device.setStatus("NORMAL");
        device.setOwnerName(blankToNull(ownerName));
        Device saved = deviceRepository.saveAndFlush(device);
        auditLogService.record(ownershipChecker.currentUserId(), "DEVICE_CREATE", "device:" + saved.getId(), n);
        return detail(saved.getId());
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> update(Long id, String name, String deviceType, Long buildingId,
                                      String location, String brandModel, LocalDate installDate,
                                      LocalDate warrantyUntil, String status, String ownerName) {
        Device device = loadScoped(id);
        String n = require(name, "设备名称不能为空");
        String type = normType(deviceType);
        validateBuilding(buildingId, device.getProjectId());
        validateDates(installDate, warrantyUntil);

        String newStatus = device.getStatus();
        if (status != null && !status.isBlank()) {
            newStatus = normStatus(status);
            if (!newStatus.equals(device.getStatus())) {
                guardTransition(device.getStatus(), newStatus);
                auditLogService.record(ownershipChecker.currentUserId(), "DEVICE_STATUS_CHANGE", "device:" + id,
                        "from=" + device.getStatus() + ",to=" + newStatus);
            }
        }
        device.setName(n);
        device.setDeviceType(type);
        device.setBuildingId(buildingId);
        device.setLocation(blankToNull(location));
        device.setBrandModel(blankToNull(brandModel));
        device.setInstallDate(installDate);
        device.setWarrantyUntil(warrantyUntil);
        device.setStatus(newStatus);
        device.setOwnerName(blankToNull(ownerName));
        deviceRepository.saveAndFlush(device);
        auditLogService.record(ownershipChecker.currentUserId(), "DEVICE_UPDATE", "device:" + id, n);
        return detail(id);
    }

    /** 仅改状态（快捷操作），写状态变更审计。 */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> changeStatus(Long id, String status) {
        Device device = loadScoped(id);
        String to = normStatus(status);
        if (to.equals(device.getStatus())) {
            throw new BizException(ErrorCode.STATE_CONFLICT, "设备已处于该状态");
        }
        guardTransition(device.getStatus(), to);
        String from = device.getStatus();
        device.setStatus(to);
        deviceRepository.saveAndFlush(device);
        auditLogService.record(ownershipChecker.currentUserId(), "DEVICE_STATUS_CHANGE", "device:" + id,
                "from=" + from + ",to=" + to);
        return detail(id);
    }

    /** 删除前校验：存在未完成（待巡检/巡检中）的巡检单时禁止删除。 */
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        Device device = loadScoped(id);
        Integer pending = jdbc.queryForObject(
                "select count(*) from inspection_order where device_id = ? and status in ('PENDING','IN_PROGRESS')",
                Integer.class, id);
        if (pending != null && pending > 0) {
            throw new BizException(ErrorCode.BUSINESS_RULE, "该设备还有 " + pending + " 张未完成巡检单，禁止删除");
        }
        deviceRepository.delete(device);
        deviceRepository.flush();
        auditLogService.record(ownershipChecker.currentUserId(), "DEVICE_DELETE", "device:" + id, device.getName());
    }

    // ---------------- 校验/工具 ----------------

    private Device loadScoped(Long id) {
        Device device = deviceRepository.findById(id)
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, "设备不存在"));
        checkScope(device.getProjectId());
        return device;
    }

    private void checkScope(Long projectId) {
        Long scope = dataScopeService.currentProjectScope();
        if (scope != null && !scope.equals(projectId)) {
            throw new BizException(ErrorCode.FORBIDDEN, "无权操作其它小区的设备");
        }
    }

    private void validateProject(Long projectId) {
        Integer exists = jdbc.queryForObject(
                "select count(*) from project where id = ? and deleted = 0", Integer.class, projectId);
        if (exists == null || exists == 0) {
            throw new BizException(ErrorCode.NOT_FOUND, "小区不存在");
        }
    }

    private void validateBuilding(Long buildingId, Long projectId) {
        if (buildingId == null) {
            return;
        }
        Integer exists = jdbc.queryForObject(
                "select count(*) from building where id = ? and project_id = ?", Integer.class, buildingId, projectId);
        if (exists == null || exists == 0) {
            throw new BizException(ErrorCode.PARAM_INVALID, "楼栋不存在或不属于所选小区");
        }
    }

    private void validateDates(LocalDate installDate, LocalDate warrantyUntil) {
        if (installDate != null && installDate.isAfter(LocalDate.now())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "安装日期不能晚于今天");
        }
        if (installDate != null && warrantyUntil != null && warrantyUntil.isBefore(installDate)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "保修到期日不能早于安装日期");
        }
    }

    private String normType(String deviceType) {
        String t = deviceType == null ? "" : deviceType.trim().toUpperCase();
        if (!TYPES.contains(t)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "设备类型不合法：" + deviceType);
        }
        return t;
    }

    private String normStatus(String status) {
        String s = status == null ? "" : status.trim().toUpperCase();
        if (!STATUSES.contains(s)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "设备状态不合法：" + status);
        }
        return s;
    }

    private void guardTransition(String from, String to) {
        if ("SCRAPPED".equals(from)) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION, "已报废设备不能变更状态");
        }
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
}
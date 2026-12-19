package com.pms.service;

import com.pms.common.BizException;
import com.pms.common.ErrorCode;
import com.pms.dto.response.RepairOrderResponse;
import com.pms.security.DataScopeService;
import com.pms.security.OwnershipChecker;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.IsoFields;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 巡检：计划 CRUD、按周期生成待巡检任务、提交记录、异常自动生成维修工单。 */
@Service
public class InspectionService {

    private static final Set<String> TYPES = Set.of("DAILY", "WEEKLY", "MONTHLY", "YEARLY");
    private static final Set<String> PLAN_STATUSES = Set.of("ACTIVE", "PAUSED");
    private static final Set<String> RESULTS = Set.of("NORMAL", "ABNORMAL");
    private static final Set<String> TASK_OPEN = Set.of("PENDING", "IN_PROGRESS");
    private static final String IMG_PATH = "^/uploads/[A-Za-z0-9_./-]+$";

    private final JdbcTemplate jdbc;
    private final FlowEngine flowEngine;
    private final DataScopeService dataScopeService;
    private final OwnershipChecker ownershipChecker;
    private final AuditLogService auditLogService;
    private final RepairOrderService repairOrderService;
    private final FileService fileService;

    public InspectionService(JdbcTemplate jdbc, DataScopeService dataScopeService,
                             OwnershipChecker ownershipChecker, AuditLogService auditLogService,
                             RepairOrderService repairOrderService, FileService fileService, FlowEngine flowEngine) {
        this.jdbc = jdbc;
        this.flowEngine = flowEngine;
        this.dataScopeService = dataScopeService;
        this.ownershipChecker = ownershipChecker;
        this.auditLogService = auditLogService;
        this.repairOrderService = repairOrderService;
        this.fileService = fileService;
    }

    // ---------------- 计划 ----------------

    @Transactional(readOnly = true)
    public Map<String, Object> planPage(Long projectId, String status, String inspectionType, String keyword,
                                        int page, int pageSize) {
        StringBuilder sql = new StringBuilder(
                "select p.id, p.name, p.project_id, pr.name as project_name, p.device_id, d.name as device_name, "
                        + "p.area, p.inspection_type, p.owner_name, p.cron_expr, p.status, p.created_at, p.updated_at "
                        + "from inspection_plan p left join project pr on pr.id = p.project_id "
                        + "left join device d on d.id = p.device_id where 1=1");
        List<Object> args = new ArrayList<>();
        Long scope = dataScopeService.currentProjectScope();
        if (scope != null) {
            sql.append(" and p.project_id = ?");
            args.add(scope);
        } else if (projectId != null) {
            sql.append(" and p.project_id = ?");
            args.add(projectId);
        }
        if (status != null && !status.isBlank()) {
            sql.append(" and p.status = ?");
            args.add(status.trim());
        }
        if (inspectionType != null && !inspectionType.isBlank()) {
            sql.append(" and p.inspection_type = ?");
            args.add(inspectionType.trim());
        }
        if (keyword != null && !keyword.isBlank()) {
            sql.append(" and (p.name like ? or p.owner_name like ? or p.area like ?)");
            String kw = "%" + keyword.trim() + "%";
            args.add(kw);
            args.add(kw);
            args.add(kw);
        }
        sql.append(" order by p.id desc");
        return paged(jdbc.queryForList(sql.toString(), args.toArray()), page, pageSize);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> planDetail(Long id) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select p.id, p.name, p.project_id, pr.name as project_name, p.device_id, d.name as device_name, "
                        + "p.area, p.inspection_type, p.owner_name, p.cron_expr, p.status, p.created_at, p.updated_at "
                        + "from inspection_plan p left join project pr on pr.id = p.project_id "
                        + "left join device d on d.id = p.device_id where p.id = ?", id);
        if (rows.isEmpty()) {
            throw new BizException(ErrorCode.NOT_FOUND, "巡检计划不存在");
        }
        Map<String, Object> row = rows.get(0);
        checkScope(((Number) row.get("project_id")).longValue());
        return row;
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> createPlan(String name, Long deviceId, Long projectId,
                                          String area, String inspectionType, String ownerName, String cronExpr,
                                          String status) {
        String n = require(name, "计划名称不能为空");
        String type = normType(inspectionType);
        Long pid = dataScopeService.resolveProjectFilter(projectId);
        if (pid == null) {
            throw new BizException(ErrorCode.PARAM_REQUIRED, "请选择所属小区");
        }
        validateProject(pid);
        validateTarget(deviceId, area, pid);
        String st = normPlanStatus(status == null || status.isBlank() ? "ACTIVE" : status);

        jdbc.update("insert into inspection_plan (name, project_id, device_id, area, inspection_type, owner_name, cron_expr, status) "
                        + "values (?, ?, ?, ?, ?, ?, ?, ?)",
                n, pid, deviceId, blankToNull(area), type, blankToNull(ownerName), blankToNull(cronExpr), st);
        Long id = jdbc.queryForObject("select last_insert_id()", Long.class);
        auditLogService.record(ownershipChecker.currentUserId(), "INSPECTION_PLAN_CREATE", "inspection_plan:" + id, n);
        return planDetail(id);
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> updatePlan(Long id, String name, Long deviceId, String area, String inspectionType,
                                          String ownerName, String cronExpr, String status) {
        Map<String, Object> old = planDetail(id);
        Long pid = ((Number) old.get("project_id")).longValue();
        String n = require(name, "计划名称不能为空");
        String type = normType(inspectionType);
        validateTarget(deviceId, area, pid);
        String newStatus = old.get("status").toString();
        if (status != null && !status.isBlank()) {
            newStatus = normPlanStatus(status);
            if (!newStatus.equals(old.get("status"))) {
                auditLogService.record(ownershipChecker.currentUserId(), "INSPECTION_PLAN_STATUS", "inspection_plan:" + id,
                        "from=" + old.get("status") + ",to=" + newStatus);
            }
        }
        jdbc.update("update inspection_plan set name = ?, device_id = ?, area = ?, inspection_type = ?, "
                        + "owner_name = ?, cron_expr = ?, status = ? where id = ?",
                n, deviceId, blankToNull(area), type, blankToNull(ownerName), blankToNull(cronExpr), newStatus, id);
        auditLogService.record(ownershipChecker.currentUserId(), "INSPECTION_PLAN_UPDATE", "inspection_plan:" + id, n);
        return planDetail(id);
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> changePlanStatus(Long id, String status) {
        Map<String, Object> old = planDetail(id);
        String st = normPlanStatus(status);
        if (st.equals(old.get("status"))) {
            throw new BizException(ErrorCode.STATE_CONFLICT, "计划已处于该状态");
        }
        jdbc.update("update inspection_plan set status = ? where id = ?", st, id);
        auditLogService.record(ownershipChecker.currentUserId(), "INSPECTION_PLAN_STATUS", "inspection_plan:" + id,
                "from=" + old.get("status") + ",to=" + st);
        return planDetail(id);
    }

    @Transactional(rollbackFor = Exception.class)
    public void deletePlan(Long id) {
        Map<String, Object> plan = planDetail(id);
        // 计划删除时，未完成的任务一并取消，避免留下孤儿任务
        List<Map<String, Object>> openTasks = jdbc.queryForList(
                "select id, status from inspection_order where plan_id = ? and status in ('PENDING','IN_PROGRESS')", id);
        for (Map<String, Object> t : openTasks) {
            flowEngine.transition("INSPECTION_TASK", ((Number) t.get("id")).longValue(),
                    String.valueOf(t.get("status")), "CANCEL", "计划删除");
        }
        jdbc.update("update inspection_order set status = 'CANCELED', remark = '计划删除' "
                + "where plan_id = ? and status in ('PENDING','IN_PROGRESS')", id);
        jdbc.update("delete from inspection_plan where id = ?", id);
        auditLogService.record(ownershipChecker.currentUserId(), "INSPECTION_PLAN_DELETE", "inspection_plan:" + id,
                String.valueOf(plan.get("name")));
    }

    // ---------------- 任务生成 ----------------

    /** 每小时生成到期的待巡检任务（同一计划同一周期唯一索引防重）。 */
    @Scheduled(cron = "0 5 * * * ?")
    @Transactional(rollbackFor = Exception.class)
    public void generateScheduledTasks() {
        generateAllActive();
    }

    public int generateAllActive() {
        List<Map<String, Object>> plans = jdbc.queryForList(
                "select id, device_id, area, inspection_type, project_id from inspection_plan where status = 'ACTIVE'");
        int created = 0;
        for (Map<String, Object> p : plans) {
            created += insertTaskIfAbsent(p);
        }
        return created;
    }

    /** 手动触发某个计划本周期任务（用于演示/补跑）。 */
    @Transactional(rollbackFor = Exception.class)
    public int generateForPlan(Long planId) {
        Map<String, Object> plan = planDetail(planId);
        return insertTaskIfAbsent(jdbc.queryForMap(
                "select id, device_id, area, inspection_type, project_id from inspection_plan where id = ?", planId));
    }

    private int insertTaskIfAbsent(Map<String, Object> plan) {
        Long planId = ((Number) plan.get("id")).longValue();
        String type = String.valueOf(plan.get("inspection_type"));
        String periodKey = periodKey(type, LocalDate.now());
        Object deviceId = plan.get("device_id");
        int inserted = jdbc.update(
                "insert ignore into inspection_order (device_id, plan_id, period_key, area, status, planned_at) "
                        + "values (?, ?, ?, ?, 'PENDING', now())",
                deviceId, planId, periodKey, plan.get("area"));
        if (inserted > 0) {
            List<Long> ids = jdbc.query("select id from inspection_order where plan_id = ? and period_key = ?",
                    (rs, i) -> rs.getLong(1), planId, periodKey);
            if (!ids.isEmpty()) {
                flowEngine.transitionSystem("INSPECTION_TASK", ids.get(0), "", "GENERATE", "生成巡检任务");
            }
        }
        return inserted;
    }

    /** 周期键：日检=日期，周检=ISO 周，月检=年月，年检=年。 */
    public String periodKey(String type, LocalDate date) {
        return switch (type) {
            case "DAILY" -> date.toString();
            case "WEEKLY" -> date.get(IsoFields.WEEK_BASED_YEAR) + "-W"
                    + String.format("%02d", date.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR));
            case "MONTHLY" -> String.format("%d-%02d", date.getYear(), date.getMonthValue());
            case "YEARLY" -> String.valueOf(date.getYear());
            default -> date.toString();
        };
    }

    // ---------------- 任务 ----------------

    @Transactional(readOnly = true)
    public Map<String, Object> taskPage(Long projectId, String status, int page, int pageSize) {
        StringBuilder sql = new StringBuilder(
                "select o.id, o.plan_id, pl.name as plan_name, pl.inspection_type, o.device_id, d.name as device_name, "
                        + "o.area, o.period_key, o.planned_at, o.status, o.inspector_id, u.real_name as inspector_name, "
                        + "o.completed_at, o.remark, pl.project_id, pr.name as project_name "
                        + "from inspection_order o join inspection_plan pl on pl.id = o.plan_id "
                        + "left join device d on d.id = o.device_id left join project pr on pr.id = pl.project_id "
                        + "left join sys_user u on u.id = o.inspector_id where o.plan_id is not null");
        List<Object> args = new ArrayList<>();
        Long scope = dataScopeService.currentProjectScope();
        if (scope != null) {
            sql.append(" and pl.project_id = ?");
            args.add(scope);
        } else if (projectId != null) {
            sql.append(" and pl.project_id = ?");
            args.add(projectId);
        }
        if (status != null && !status.isBlank()) {
            sql.append(" and o.status = ?");
            args.add(status.trim());
        }
        sql.append(" order by o.id desc");
        return paged(jdbc.queryForList(sql.toString(), args.toArray()), page, pageSize);
    }

    // ---------------- 记录 ----------------

    @Transactional(readOnly = true)
    public Map<String, Object> recordPage(Long projectId, Long planId, String result, int page, int pageSize) {
        StringBuilder sql = new StringBuilder(
                "select r.id, r.plan_id, pl.name as plan_name, pl.inspection_type, r.task_id, r.inspector_id, "
                        + "u.real_name as inspector_name, r.inspected_at, r.result, r.abnormal_desc, r.image_urls, "
                        + "r.repair_order_id, pl.project_id, pr.name as project_name "
                        + "from inspection_record r join inspection_plan pl on pl.id = r.plan_id "
                        + "left join project pr on pr.id = pl.project_id left join sys_user u on u.id = r.inspector_id "
                        + "where 1=1");
        List<Object> args = new ArrayList<>();
        Long scope = dataScopeService.currentProjectScope();
        if (scope != null) {
            sql.append(" and pl.project_id = ?");
            args.add(scope);
        } else if (projectId != null) {
            sql.append(" and pl.project_id = ?");
            args.add(projectId);
        }
        if (planId != null) {
            sql.append(" and r.plan_id = ?");
            args.add(planId);
        }
        if (result != null && !result.isBlank()) {
            sql.append(" and r.result = ?");
            args.add(result.trim());
        }
        sql.append(" order by r.id desc");
        return paged(jdbc.queryForList(sql.toString(), args.toArray()), page, pageSize);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> recordDetail(Long id) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select r.id, r.plan_id, pl.name as plan_name, pl.inspection_type, r.task_id, r.inspector_id, "
                        + "u.real_name as inspector_name, r.inspected_at, r.result, r.abnormal_desc, r.image_urls, "
                        + "r.repair_order_id, pl.project_id, pr.name as project_name "
                        + "from inspection_record r join inspection_plan pl on pl.id = r.plan_id "
                        + "left join project pr on pr.id = pl.project_id left join sys_user u on u.id = r.inspector_id "
                        + "where r.id = ?", id);
        if (rows.isEmpty()) {
            throw new BizException(ErrorCode.NOT_FOUND, "巡检记录不存在");
        }
        Map<String, Object> row = rows.get(0);
        checkScope(((Number) row.get("project_id")).longValue());
        return row;
    }

    /** 巡检人提交记录：可关联待巡检任务（置完成）；异常自动生成维修工单。 */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> submitRecord(Long planId, Long taskId, LocalDateTime inspectedAt,
                                            String result, String abnormalDesc, List<String> images) {
        Map<String, Object> plan = planDetail(planId);
        Long operator = ownershipChecker.currentUserId();
        String res = result == null ? "" : result.trim().toUpperCase();
        if (!RESULTS.contains(res)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "巡检结果只能是 NORMAL 或 ABNORMAL");
        }
        String desc = blankToNull(abnormalDesc);
        if ("ABNORMAL".equals(res) && desc == null) {
            throw new BizException(ErrorCode.PARAM_REQUIRED, "异常巡检必须填写异常描述");
        }
        String imageUrls = normalizeImages(images);

        if (taskId != null) {
            List<Map<String, Object>> tasks = jdbc.queryForList(
                    "select id, status, plan_id from inspection_order where id = ? and plan_id = ?", taskId, planId);
            if (tasks.isEmpty()) {
                throw new BizException(ErrorCode.NOT_FOUND, "巡检任务不存在或不属于该计划");
            }
            String taskStatus = String.valueOf(tasks.get(0).get("status"));
            if (!TASK_OPEN.contains(taskStatus)) {
                throw new BizException(ErrorCode.ILLEGAL_TRANSITION, "任务已完成或已取消，不能重复提交");
            }
            jdbc.update("update inspection_order set status = 'COMPLETED', inspector_id = ?, completed_at = now(), "
                    + "remark = ? where id = ?", operator, "巡检提交：" + res, taskId);
        }

        Long repairOrderId = null;
        if ("ABNORMAL".equals(res)) {
            Long projectId = ((Number) plan.get("project_id")).longValue();
            Long houseId = pickHouse(plan.get("device_id"), projectId);
            if (houseId == null) {
                throw new BizException(ErrorCode.BUSINESS_RULE, "该小区尚未登记房屋，无法自动生成维修工单");
            }
            String category = categoryFor(plan.get("device_id"));
            String title = "【巡检异常】" + plan.get("name") + "：" + desc;
            if (title.length() > 500) {
                title = title.substring(0, 500);
            }
            RepairOrderResponse order = repairOrderService.createFromInspection(houseId, category, title, operator);
            repairOrderId = order.id();
        }

        jdbc.update("insert into inspection_record (plan_id, task_id, inspector_id, inspected_at, result, abnormal_desc, image_urls, repair_order_id) "
                        + "values (?, ?, ?, ?, ?, ?, ?, ?)",
                planId, taskId, operator, inspectedAt == null ? LocalDateTime.now() : inspectedAt,
                res, desc, imageUrls, repairOrderId);
        Long recordId = jdbc.queryForObject("select last_insert_id()", Long.class);
        // 图片 URL 统一登记到 attachment 表（biz_type=INSPECTION, biz_id=记录ID）
        fileService.registerUrls("INSPECTION", recordId, imageUrls, operator);
        auditLogService.record(operator, "INSPECTION_RECORD_SUBMIT", "inspection_record:" + recordId,
                "plan=" + planId + ",task=" + taskId + ",result=" + res
                        + (repairOrderId == null ? "" : ",repairOrder=" + repairOrderId));
        return recordDetail(recordId);
    }

    // ---------------- 工具 ----------------

    private Long pickHouse(Object deviceId, Long projectId) {
        if (deviceId != null) {
            List<Long> byBuilding = jdbc.query(
                    "select h.id from house h join unit u on u.id = h.unit_id "
                            + "join device d on d.building_id = u.building_id where d.id = ? order by h.id limit 1",
                    (rs, i) -> rs.getLong(1), ((Number) deviceId).longValue());
            if (!byBuilding.isEmpty()) {
                return byBuilding.get(0);
            }
        }
        List<Long> byProject = jdbc.query(
                "select id from house where project_id = ? order by id limit 1",
                (rs, i) -> rs.getLong(1), projectId);
        return byProject.isEmpty() ? null : byProject.get(0);
    }

    private String categoryFor(Object deviceId) {
        if (deviceId == null) {
            return "PUBLIC";
        }
        List<String> types = jdbc.query(
                "select device_type from device where id = ?",
                (rs, i) -> rs.getString(1), ((Number) deviceId).longValue());
        if (types.isEmpty()) {
            return "PUBLIC";
        }
        return switch (types.get(0)) {
            case "ELEVATOR" -> "ELEVATOR";
            case "PUMP" -> "WATER";
            case "ACCESS" -> "DOOR";
            case "SURVEILLANCE" -> "ELECTRIC";
            default -> "PUBLIC";
        };
    }

    private String normalizeImages(List<String> images) {
        if (images == null || images.isEmpty()) {
            return null;
        }
        if (images.size() > 9) {
            throw new BizException(ErrorCode.PARAM_INVALID, "巡检图片最多 9 张");
        }
        List<String> cleaned = new ArrayList<>();
        for (String img : images) {
            if (img == null || !img.matches(IMG_PATH)) {
                throw new BizException(ErrorCode.PARAM_INVALID, "图片地址不合法：" + img);
            }
            cleaned.add(img);
        }
        return String.join(",", cleaned);
    }

    private void validateTarget(Long deviceId, String area, Long projectId) {
        if (deviceId == null && (area == null || area.isBlank())) {
            throw new BizException(ErrorCode.PARAM_REQUIRED, "设备与巡检区域至少填写一个");
        }
        if (deviceId != null) {
            Integer exists = jdbc.queryForObject(
                    "select count(*) from device where id = ? and project_id = ?", Integer.class, deviceId, projectId);
            if (exists == null || exists == 0) {
                throw new BizException(ErrorCode.PARAM_INVALID, "设备不存在或不属于所选小区");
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

    private void checkScope(Long projectId) {
        Long scope = dataScopeService.currentProjectScope();
        if (scope != null && !scope.equals(projectId)) {
            throw new BizException(ErrorCode.FORBIDDEN, "无权操作其它小区的巡检数据");
        }
    }

    private String normType(String type) {
        String t = type == null ? "" : type.trim().toUpperCase();
        if (!TYPES.contains(t)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "巡检类型不合法：" + type);
        }
        return t;
    }

    private String normPlanStatus(String status) {
        String s = status == null ? "" : status.trim().toUpperCase();
        if (!PLAN_STATUSES.contains(s)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "计划状态不合法：" + status);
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
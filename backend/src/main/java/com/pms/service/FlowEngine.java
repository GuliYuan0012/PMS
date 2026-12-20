package com.pms.service;

import com.pms.audit.Audit;
import com.pms.common.BizException;
import com.pms.common.ErrorCode;
import com.pms.security.UserPrincipal;
import jakarta.annotation.PostConstruct;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

/**
 * 统一状态流转引擎（配置驱动）：
 * <ul>
 *   <li>状态集合 + 合法流转表 + 操作角色 来自 flow_state / flow_transition（启动加载缓存）</li>
 *   <li>非法流转统一抛 {@link ErrorCode#ILLEGAL_TRANSITION}（2001，HTTP 409）</li>
 *   <li>流转日志统一写 flow_log；REPAIR_ORDER 同时写现有 repair_order_log（兼容旧日志表）</li>
 * </ul>
 */
@Service
public class FlowEngine {

    private static final Logger log = LoggerFactory.getLogger(FlowEngine.class);

    private record Transition(String module, String from, String action, String to, Set<String> roles,
                              String requiredPermission, boolean requiresReason, boolean enabled) {
    }

    private final JdbcTemplate jdbc;
    /** module|from|action -> transition */
    private final Map<String, Transition> transitions = new ConcurrentHashMap<>();
    /** module -> states（按 sort 排序） */
    private final Map<String, List<Map<String, Object>>> states = new ConcurrentHashMap<>();

    public FlowEngine(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @PostConstruct
    public void load() {
        reload();
    }

    /** 重新加载配置（配置表变更后调用；读取时若缓存为空也会尝试加载）。 */
    public void reload() {
        try {
            Map<String, Transition> nextTransitions = new HashMap<>();
            Map<String, List<Map<String, Object>>> nextStates = new HashMap<>();
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "select module_code, state_code, state_name, terminal, sort from flow_state order by module_code, sort, id");
            for (Map<String, Object> r : rows) {
                nextStates.computeIfAbsent(String.valueOf(r.get("module_code")), k -> new ArrayList<>()).add(r);
            }
            List<Map<String, Object>> trows = jdbc.queryForList(
                    "select module_code, from_state, action, to_state, allowed_roles, required_permission, "
                            + "requires_reason, enabled from flow_transition order by module_code, sort, id");
            for (Map<String, Object> r : trows) {
                String module = String.valueOf(r.get("module_code"));
                String from = r.get("from_state") == null ? "" : String.valueOf(r.get("from_state"));
                String action = String.valueOf(r.get("action")).toUpperCase();
                String to = String.valueOf(r.get("to_state"));
                Set<String> roles = new LinkedHashSet<>();
                String roleCsv = r.get("allowed_roles") == null ? "ANY" : String.valueOf(r.get("allowed_roles"));
                for (String s : roleCsv.split(",")) {
                    if (!s.isBlank()) {
                        roles.add(s.trim().toUpperCase());
                    }
                }
                boolean requiresReason = truthy(r.get("requires_reason"));
                boolean enabled = r.get("enabled") == null || truthy(r.get("enabled"));
                String requiredPerm = r.get("required_permission") == null ? null
                        : String.valueOf(r.get("required_permission"));
                Transition t = new Transition(module, from, action, to, roles, requiredPerm, requiresReason, enabled);
                nextTransitions.put(key(module, from, action), t);
            }
            transitions.clear();
            transitions.putAll(nextTransitions);
            states.clear();
            states.putAll(nextStates);
        } catch (Exception e) {
            // 启动早期表不存在时不阻断启动；后续调用会再次尝试加载
            log.warn("加载状态流转配置失败（稍后重试）: {}", e.getMessage());
        }
    }

    private boolean truthy(Object v) {
        if (v == null) {
            return false;
        }
        if (v instanceof Boolean b) {
            return b;
        }
        if (v instanceof Number n) {
            return n.intValue() != 0;
        }
        String s = String.valueOf(v);
        return "1".equals(s) || "true".equalsIgnoreCase(s);
    }

    private boolean ensureLoaded() {
        return !transitions.isEmpty() || !states.isEmpty();
    }

    private Transition find(String module, String from, String action) {
        if (!ensureLoaded()) {
            reload();
        }
        String f = from == null ? "" : from;
        String a = action == null ? "" : action.toUpperCase();
        Transition t = transitions.get(key(module, f, a));
        if (t != null && !t.enabled) {
            return null;
        }
        return t;
    }

    private String key(String module, String from, String action) {
        return module + "|" + from + "|" + action;
    }

    // ---------------- 校验/查询 ----------------

    /** 计算下一状态；不存在/非法流转统一抛 BizException(2001)。 */
    public String next(String module, String from, String action) {
        Transition t = find(module, from, action);
        if (t == null) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION,
                    "状态 " + (from == null ? "无" : from) + " 不允许执行 " + action);
        }
        return t.to();
    }

    public boolean canTransit(String module, String from, String action) {
        return find(module, from, action) != null;
    }

    /** 该动作是否（任一来源状态）要求填写原因。 */
    public boolean requiresReason(String module, String action) {
        if (!ensureLoaded()) {
            reload();
        }
        String a = action == null ? "" : action.toUpperCase();
        for (Transition t : transitions.values()) {
            if (t.module().equals(module) && t.action().equals(a) && t.requiresReason()) {
                return true;
            }
        }
        return false;
    }

    public List<String> activeStates(String module) {
        return statesOf(module).stream()
                .filter(s -> !truthy(s.get("terminal")))
                .map(s -> String.valueOf(s.get("state_code")))
                .toList();
    }

    public boolean isTerminal(String module, String state) {
        for (Map<String, Object> s : statesOf(module)) {
            if (String.valueOf(s.get("state_code")).equals(state)) {
                return truthy(s.get("terminal"));
            }
        }
        return false;
    }

    private List<Map<String, Object>> statesOf(String module) {
        if (!ensureLoaded()) {
            reload();
        }
        return states.getOrDefault(module, List.of());
    }

    // ---------------- 流转 + 统一日志 ----------------

    /** 以当前登录用户身份执行流转校验并写日志，返回目标状态（业务表由模块自行更新）。 */
    @Audit(module = "flow", action = "STATE_TRANSITION", target = "flow")
    public String transition(String module, Long bizId, String from, String action, String remark) {
        String role = "SYSTEM";
        Long userId = 0L;
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof UserPrincipal p) {
            role = p.role() == null ? "SYSTEM" : p.role();
            userId = p.userId();
            // 状态机操作角色 -> 权限点（当前登录用户校验；内部/系统显式调用 transitionAs/transitionSystem 不受限）
            Transition t = find(module, from, action);
            if (t != null && t.requiredPermission() != null) {
                boolean has = auth.getAuthorities().stream()
                        .anyMatch(a -> t.requiredPermission().equals(a.getAuthority()));
                if (!has) {
                    throw new BizException(ErrorCode.ILLEGAL_TRANSITION,
                            "当前用户缺少流转所需权限点：" + t.requiredPermission());
                }
            }
        }
        return transitionAs(module, bizId, from, action, role, userId, remark);
    }

    /** 指定角色/操作人执行（系统任务/后台任务用 SYSTEM）。 */
    @Audit(module = "flow", action = "STATE_TRANSITION", target = "flow")
    public String transitionSystem(String module, Long bizId, String from, String action, String remark) {
        return transitionAs(module, bizId, from, action, "SYSTEM", 0L, remark);
    }

    /** 核心方法：校验流转 + 校验角色 + 校验原因 + 写 flow_log（REPAIR_ORDER 同步写 repair_order_log）。 */
    @Audit(module = "flow", action = "STATE_TRANSITION", target = "flow")
    public String transitionAs(String module, Long bizId, String from, String action, String role,
                               Long operatorId, String remark) {
        Transition t = find(module, from, action);
        if (t == null) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION,
                    "状态 " + (from == null ? "无" : from) + " 不允许执行 " + action);
        }
        String r = role == null ? "SYSTEM" : role.toUpperCase();
        // SYSTEM（定时任务/内部显式系统调用）不受角色/权限限制；ANY 表示任意角色
        if (!"SYSTEM".equals(r) && !t.roles().contains("ANY") && !t.roles().contains(r)) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION,
                    "当前角色无权执行该流转：" + action + "（需要 " + t.roles() + "）");
        }
        if (t.requiresReason() && (remark == null || remark.isBlank())) {
            throw new BizException(ErrorCode.PARAM_REQUIRED, "执行 " + action + " 必须填写原因/说明");
        }
        String f = from == null ? "" : from;
        Long op = operatorId == null ? 0L : operatorId;
        jdbc.update("insert into flow_log (module_code, biz_id, action, from_state, to_state, operator_id, "
                        + "operator_role, remark) values (?, ?, ?, ?, ?, ?, ?, ?)",
                module, bizId, t.action(), f, t.to(), op, r, remark);
        if ("REPAIR_ORDER".equals(module)) {
            // 兼容现有日志表 repair_order_log（工单详情/看板仍读取它）
            jdbc.update("insert into repair_order_log (order_id, action, from_status, to_status, operator_id, remark) "
                            + "values (?, ?, ?, ?, ?, ?)",
                    bizId, t.action(), f.isEmpty() ? null : f, t.to(), op, remark);
        }
        return t.to();
    }

    // ---------------- 配置矩阵（管理端查看） ----------------

    public List<Map<String, Object>> matrix(String moduleFilter) {
        if (!ensureLoaded()) {
            reload();
        }
        List<Map<String, Object>> out = new ArrayList<>();
        List<String> modules = new ArrayList<>(states.keySet());
        Set<String> extra = new LinkedHashSet<>();
        for (Transition t : transitions.values()) {
            extra.add(t.module());
        }
        for (String m : extra) {
            if (!modules.contains(m)) {
                modules.add(m);
            }
        }
        modules.sort(Comparator.naturalOrder());
        for (String module : modules) {
            if (moduleFilter != null && !moduleFilter.isBlank() && !module.equalsIgnoreCase(moduleFilter.trim())) {
                continue;
            }
            List<Map<String, Object>> st = new ArrayList<>();
            for (Map<String, Object> s : statesOf(module)) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("stateCode", s.get("state_code"));
                item.put("stateName", s.get("state_name"));
                item.put("terminal", truthy(s.get("terminal")));
                item.put("sort", s.get("sort"));
                st.add(item);
            }
            List<Map<String, Object>> tr = new ArrayList<>();
            transitions.values().stream()
                    .filter(t -> t.module().equals(module))
                    .sorted(Comparator.comparing(Transition::from).thenComparing(Transition::action))
                    .forEach(t -> {
                        Map<String, Object> item = new LinkedHashMap<>();
                        item.put("from", t.from());
                        item.put("action", t.action());
                        item.put("to", t.to());
                        item.put("allowedRoles", new ArrayList<>(t.roles()));
                        item.put("requiredPermission", t.requiredPermission());
                        item.put("requiresReason", t.requiresReason());
                        item.put("enabled", t.enabled());
                        tr.add(item);
                    });
            Map<String, Object> mod = new LinkedHashMap<>();
            mod.put("module", module);
            mod.put("states", st);
            mod.put("transitions", tr);
            out.add(mod);
        }
        return out;
    }
}

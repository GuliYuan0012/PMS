package com.pms.service;

import java.util.List;
import org.springframework.stereotype.Component;

/**
 * 工单状态机（兼容旧调用）：状态值与动作常量保持不变，流转校验/角色/日志全部委托 {@link FlowEngine}
 * （配置表 flow_state / flow_transition，模块 REPAIR_ORDER）。
 *
 * @deprecated 新代码请直接使用 {@link FlowEngine}；本类仅保留工单模块既有调用与常量。
 */
@Deprecated
@Component
public class OrderStatusMachine {

    public static final String PENDING = "PENDING";
    public static final String ASSIGNED = "ASSIGNED";
    public static final String ACCEPTED = "ACCEPTED";
    public static final String IN_PROGRESS = "IN_PROGRESS";
    public static final String WAITING_PARTS = "WAITING_PARTS";
    public static final String NO_ACCESS = "NO_ACCESS";
    public static final String PENDING_ACCEPT = "PENDING_ACCEPT";
    public static final String COMPLETED = "COMPLETED";
    public static final String CLOSED = "CLOSED";
    public static final String CANCELED = "CANCELED";
    public static final String MERGED = "MERGED";

    /** 动作常量：与 flow_transition.action 一一对应。 */
    public static final String SUBMIT = "SUBMIT";
    public static final String ASSIGN = "ASSIGN";
    public static final String ACCEPT = "ACCEPT";
    public static final String REJECT = "REJECT";
    public static final String START = "START";
    public static final String SUSPEND = "SUSPEND";
    public static final String RESUME = "RESUME";
    public static final String NO_ACCESS_REPORT = "NO_ACCESS";
    public static final String COMPLETE = "COMPLETE";
    public static final String ACCEPTANCE = "ACCEPTANCE";
    public static final String ACCEPTANCE_REJECT = "ACCEPTANCE_REJECT";
    public static final String CANCEL = "CANCEL";
    public static final String MERGE = "MERGE";
    public static final String INVALIDATE = "INVALIDATE";
    public static final String REOPEN = "REOPEN";

    private final FlowEngine flowEngine;

    public OrderStatusMachine(FlowEngine flowEngine) {
        this.flowEngine = flowEngine;
    }

    /** 在办状态（与原 OrderStatusMachine.ACTIVE 保持一致，列表接口只返回这些）。 */
    private static final List<String> ACTIVE = List.of(
            PENDING, ASSIGNED, ACCEPTED, IN_PROGRESS, WAITING_PARTS, NO_ACCESS, PENDING_ACCEPT);

    public List<String> activeStatuses() {
        return ACTIVE;
    }

    public boolean isTerminal(String status) {
        return flowEngine.isTerminal("REPAIR_ORDER", status);
    }

    /** 判断某状态是否允许某动作，供 Controller/前端预判使用。 */
    public boolean canTransit(String from, String action) {
        return flowEngine.canTransit("REPAIR_ORDER", from, action);
    }

    /** 计算下一状态；非法流转统一抛 BizException(2001)。 */
    public String next(String from, String action) {
        return flowEngine.next("REPAIR_ORDER", from, action);
    }

    /** 该动作是否要求填写原因（驳回类必须填）。 */
    public boolean requiresReason(String action) {
        return flowEngine.requiresReason("REPAIR_ORDER", action);
    }
}

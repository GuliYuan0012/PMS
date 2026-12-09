package com.pms.service;

import com.pms.common.BizException;
import com.pms.common.ErrorCode;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * 工单状态机（对应需求里的"商品状态机"）。
 *
 * <p>状态与动作严格对齐 {@code docs/01-需求.md} §4.1 的状态流转表，
 * 以**配置表**形式集中定义，任何状态变更都必须经过 {@link #next(String, String)}，
 * 禁止在业务代码里直接 {@code setStatus}。
 *
 * <p>动作别名：需求中的 approve→ASSIGN、reject→ACCEPTANCE_REJECT/REJECT、
 * offline→INVALIDATE、relist→REOPEN。
 * 其中 reserve / release / sold 属于电商"下单占用"语义，本系统（工单）无对应状态，**未纳入**。
 */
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

    /** 动作常量：与状态表"动作"列一一对应。 */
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

    /**
     * 状态流转配置表：从状态 → (动作 → 目标状态)。
     */
    private static final Map<String, Map<String, String>> TRANSITIONS = Map.of(
            // 无 → 待受理 在 create 时直接置 PENDING，不在此表
            PENDING, Map.of(
                    ASSIGN, ASSIGNED,
                    MERGE, MERGED,
                    INVALIDATE, CLOSED,
                    CANCEL, CANCELED),
            ASSIGNED, Map.of(
                    ACCEPT, ACCEPTED,
                    REJECT, PENDING,
                    ASSIGN, ASSIGNED,       // 转派：状态不变、换责任人
                    INVALIDATE, PENDING),   // 撤回派单
            ACCEPTED, Map.of(
                    START, IN_PROGRESS,
                    CANCEL, CANCELED),
            IN_PROGRESS, Map.of(
                    SUSPEND, WAITING_PARTS,
                    NO_ACCESS_REPORT, NO_ACCESS,
                    COMPLETE, PENDING_ACCEPT,
                    ACCEPTANCE_REJECT, IN_PROGRESS),
            WAITING_PARTS, Map.of(
                    RESUME, IN_PROGRESS),
            NO_ACCESS, Map.of(
                    ASSIGN, ASSIGNED),
            PENDING_ACCEPT, Map.of(
                    ACCEPTANCE, COMPLETED,
                    ACCEPTANCE_REJECT, IN_PROGRESS),
            COMPLETED, Map.of(
                    INVALIDATE, CLOSED,
                    REOPEN, IN_PROGRESS)
    );

    /** 终态：不允许任何流转。 */
    private static final List<String> TERMINAL = List.of(CLOSED, CANCELED, MERGED);

    /** 在办状态：列表接口只返回这些（对应"只返回在售商品"）。 */
    private static final List<String> ACTIVE = List.of(
            PENDING, ASSIGNED, ACCEPTED, IN_PROGRESS, WAITING_PARTS, NO_ACCESS, PENDING_ACCEPT);

    public List<String> activeStatuses() {
        return ACTIVE;
    }

    public boolean isTerminal(String status) {
        return TERMINAL.contains(status);
    }

    /** 判断某状态是否允许某动作，供 Controller/前端预判使用。 */
    public boolean canTransit(String from, String action) {
        return TRANSITIONS.getOrDefault(from, Map.of()).containsKey(action);
    }

    /**
     * 计算下一状态；非法流转抛 {@code BizException(2001)}。
     */
    public String next(String from, String action) {
        String to = TRANSITIONS.getOrDefault(from, Map.of()).get(action);
        if (to == null) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION,
                    "状态 " + from + " 不允许执行 " + action);
        }
        return to;
    }

    /** 该动作是否要求填写原因（驳回类必须填）。 */
    public boolean requiresReason(String action) {
        return ACCEPTANCE_REJECT.equals(action) || REJECT.equals(action) || INVALIDATE.equals(action);
    }
}

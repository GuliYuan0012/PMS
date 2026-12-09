package com.pms.service;

import com.pms.common.BizException;
import com.pms.common.ErrorCode;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * 订单（支付流水）状态机：配置表驱动，非法流转抛 2001。
 *
 * <p>状态映射：PENDING 意向 → SUCCESS 卖家确认 → COMPLETED 买家确认完成；
 * PENDING → FAILED 卖家拒绝；PENDING → CANCELED 取消/超时。
 */
@Component
public class PaymentStatusMachine {

    public static final String PENDING = "PENDING";
    public static final String SUCCESS = "SUCCESS";
    public static final String COMPLETED = "COMPLETED";
    public static final String FAILED = "FAILED";
    public static final String CANCELED = "CANCELED";

    public static final String CONFIRM = "CONFIRM";
    public static final String REJECT = "REJECT";
    public static final String COMPLETE = "COMPLETE";
    public static final String CANCEL = "CANCEL";
    public static final String EXPIRE = "EXPIRE";

    private static final Map<String, Map<String, String>> TRANSITIONS = Map.of(
            PENDING, Map.of(
                    CONFIRM, SUCCESS,
                    REJECT, FAILED,
                    CANCEL, CANCELED,
                    EXPIRE, CANCELED),
            SUCCESS, Map.of(
                    COMPLETE, COMPLETED),
            COMPLETED, Map.of(),
            FAILED, Map.of(),
            CANCELED, Map.of()
    );

    public boolean canTransit(String from, String action) {
        return TRANSITIONS.getOrDefault(from, Map.of()).containsKey(action);
    }

    public String next(String from, String action) {
        String to = TRANSITIONS.getOrDefault(from, Map.of()).get(action);
        if (to == null) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION, "订单状态 " + from + " 不允许执行 " + action);
        }
        return to;
    }
}
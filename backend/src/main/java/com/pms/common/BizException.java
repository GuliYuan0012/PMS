package com.pms.common;

/**
 * 业务异常：由 Service 层主动抛出，由全局异常处理器翻译成统一返回体。
 *
 * <p>示例：{@code throw new BizException(ErrorCode.STATE_CONFLICT, "工单已关闭，不能再次派单");}
 */
public class BizException extends RuntimeException {

    private final int code;

    public BizException(ErrorCode errorCode) {
        super(errorCode.message());
        this.code = errorCode.code();
    }

    public BizException(ErrorCode errorCode, String message) {
        super(message);
        this.code = errorCode.code();
    }

    public int getCode() {
        return code;
    }

    /** 供全局异常处理器推导 HTTP 状态码。 */
    public int getHttpStatus() {
        return code / 100;
    }
}

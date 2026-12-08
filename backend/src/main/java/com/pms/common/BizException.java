package com.pms.common;

/**
 * 业务异常：由 Service 层主动抛出，由全局异常处理器翻译成统一返回体。
 *
 * <p>示例：{@code throw new BizException(ErrorCode.FORBIDDEN, "无权操作该数据");}
 */
public class BizException extends RuntimeException {

    private final int code;
    private final int httpStatus;

    public BizException(ErrorCode errorCode) {
        super(errorCode.message());
        this.code = errorCode.code();
        this.httpStatus = errorCode.httpStatus();
    }

    public BizException(ErrorCode errorCode, String message) {
        super(message);
        this.code = errorCode.code();
        this.httpStatus = errorCode.httpStatus();
    }

    public int getCode() {
        return code;
    }

    /** 显式携带 HTTP 状态，避免用 code/100 推导（1002 会算成 10）。 */
    public int getHttpStatus() {
        return httpStatus;
    }
}

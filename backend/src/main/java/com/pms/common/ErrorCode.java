package com.pms.common;

/**
 * 业务错误码。
 *
 * <p>业务码与 HTTP 状态码**分开维护**：像 1002/1003 这类三位业务码无法用除 100 的方式推导，
 * 因此每条错误码都显式声明 HTTP 状态。
 */
public enum ErrorCode {

    SUCCESS(0, 200, "ok"),

    PARAM_REQUIRED(1001, 400, "缺少必需参数"),
    PARAM_INVALID(40001, 400, "参数校验失败"),
    BODY_UNREADABLE(40002, 400, "请求体格式错误"),

    UNAUTHORIZED(1002, 401, "未登录或令牌缺失"),
    TOKEN_EXPIRED(1002, 401, "登录已过期，请重新登录"),
    TOKEN_INVALID(1002, 401, "令牌无效"),

    FORBIDDEN(1003, 403, "无权访问该资源"),
    ACCOUNT_DISABLED(1003, 403, "账号已被禁用"),

    NOT_FOUND(40401, 404, "资源不存在"),

    ILLEGAL_TRANSITION(2001, 409, "当前状态不允许该流转"),
    STATE_CONFLICT(40901, 409, "当前状态不允许该操作"),
    DUPLICATE_SUBMIT(40902, 409, "请勿重复提交"),

    BUSINESS_RULE(42201, 422, "业务规则不满足"),
    TOO_MANY_REQUESTS(42901, 429, "请求过于频繁"),

    INTERNAL_ERROR(50001, 500, "服务器内部错误"),
    SERVICE_UNAVAILABLE(50301, 503, "服务暂不可用");

    private final int code;
    private final int httpStatus;
    private final String message;

    ErrorCode(int code, int httpStatus, String message) {
        this.code = code;
        this.httpStatus = httpStatus;
        this.message = message;
    }

    public int code() {
        return code;
    }

    public int httpStatus() {
        return httpStatus;
    }

    public String message() {
        return message;
    }
}

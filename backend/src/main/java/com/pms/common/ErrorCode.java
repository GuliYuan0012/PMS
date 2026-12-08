package com.pms.common;

/**
 * 业务错误码。
 * <p>命名规则：HTTP 状态段 + 2 位业务序号，与 {@code docs/02-架构.md} §5.2 保持一致。
 */
public enum ErrorCode {

    SUCCESS(0, "ok"),

    PARAM_INVALID(40001, "参数校验失败"),
    BODY_UNREADABLE(40002, "请求体格式错误"),

    UNAUTHORIZED(40101, "未登录或令牌缺失"),
    TOKEN_EXPIRED(40102, "登录已过期，请重新登录"),
    TOKEN_INVALID(40103, "令牌无效"),

    FORBIDDEN(40301, "无权访问该资源"),
    ACCOUNT_DISABLED(40302, "账号已被禁用"),

    NOT_FOUND(40401, "资源不存在"),

    STATE_CONFLICT(40901, "当前状态不允许该操作"),
    DUPLICATE_SUBMIT(40902, "请勿重复提交"),

    BUSINESS_RULE(42201, "业务规则不满足"),
    TOO_MANY_REQUESTS(42901, "请求过于频繁"),

    INTERNAL_ERROR(50001, "服务器内部错误"),
    SERVICE_UNAVAILABLE(50301, "服务暂不可用");

    private final int code;
    private final String message;

    ErrorCode(int code, String message) {
        this.code = code;
        this.message = message;
    }

    public int code() {
        return code;
    }

    public String message() {
        return message;
    }

    /** 由业务码推导 HTTP 状态码，例如 40301 -> 403。 */
    public int httpStatus() {
        return code / 100;
    }
}

package com.pms.sms;

/** 外部通道发送结果。 */
public record SmsSendResult(boolean success, boolean skipped, String message) {

    public static SmsSendResult ok(String message) {
        return new SmsSendResult(true, false, message);
    }

    public static SmsSendResult skipped(String message) {
        return new SmsSendResult(false, true, message);
    }

    public static SmsSendResult fail(String message) {
        return new SmsSendResult(false, false, message);
    }
}

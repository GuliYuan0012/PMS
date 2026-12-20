package com.pms.service;

import java.util.Locale;

/**
 * 站内通知类型统一枚举（与 notification.type 的 CHECK 约束、短信模板 code 一一对应）。
 *
 * <p>历史调用里用字符串 type（如 "BILL"）的地方统一改为本枚举；字符串入口仅保留在
 * {@code NotificationService} 的 @Deprecated 兼容方法与本枚举的解析方法中。
 */
public enum NotificationType {

    BILL("账单通知"),
    ORDER("工单通知"),
    NOTICE("公告通知"),
    SYSTEM("系统通知");

    private final String label;

    NotificationType(String label) {
        this.label = label;
    }

    public String code() {
        return name();
    }

    public String label() {
        return label;
    }

    /** 宽松解析（忽略大小写/空白）；非法或空返回 null，由调用方决定是否兜底 SYSTEM。 */
    public static NotificationType fromCode(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        String c = code.trim().toUpperCase(Locale.ROOT);
        for (NotificationType t : values()) {
            if (t.name().equals(c)) {
                return t;
            }
        }
        return null;
    }

    public static boolean isValid(String code) {
        return fromCode(code) != null;
    }
}

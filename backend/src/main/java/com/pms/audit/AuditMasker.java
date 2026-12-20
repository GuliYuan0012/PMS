package com.pms.audit;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.lang.reflect.Method;
import java.lang.reflect.RecordComponent;
import java.math.BigDecimal;
import java.time.temporal.Temporal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.security.core.Authentication;
import org.springframework.web.multipart.MultipartFile;

/**
 * 审计脱敏规则集中配置（唯一的脱敏入口）。
 *
 * <ul>
 *   <li>文本规则：手机号、身份证号、邮箱、银行卡号、Bearer 令牌</li>
 *   <li>敏感字段名：密码/令牌/密钥/授权/配置值等，字段值整体替换为 ***</li>
 * </ul>
 */
public final class AuditMasker {

    private static final int MAX_TEXT = 400;
    private static final int MAX_PARAM_TOTAL = 1200;

    private static final Pattern ID_CARD = Pattern.compile("(?<![0-9A-Za-z])\\d{14}\\d{3}[0-9Xx](?![0-9A-Za-z])");
    /** 11 位手机号，第二位 3~9 */
    private static final Pattern PHONE = Pattern.compile("(?<!\\d)(1[3-9]\\d)\\d{4}(\\d{4})(?!\\d)");
    private static final Pattern EMAIL = Pattern.compile("([A-Za-z0-9._%+-])[A-Za-z0-9._%+-]*@([A-Za-z0-9.-]+)");
    private static final Pattern BANK_CARD = Pattern.compile("(?<!\\d)(\\d{4})\\d{8,11}(\\d{4})(?!\\d)");
    private static final Pattern BEARER = Pattern.compile("(?i)(bearer\\s+)[A-Za-z0-9._~+/=-]+");

    /** 敏感字段名（小写，包含匹配） */
    private static final Set<String> SENSITIVE_KEYS = Set.of(
            "password", "passwd", "pwd", "oldpassword", "newpassword", "confirmpassword",
            "token", "accesstoken", "refreshtoken", "secret", "clientsecret", "authorization", "cookie",
            "accesskey", "accesssecret", "configvalue", "idcard", "idno", "bankcard", "cvv", "captcha", "smscode");

    private AuditMasker() {
    }

    /** 文本脱敏：规则集中在此，按顺序应用。 */
    public static String mask(String text) {
        if (text == null || text.isEmpty()) {
            return text;
        }
        String out = text;
        out = ID_CARD.matcher(out).replaceAll(m -> m.group().substring(0, 4) + "**********" + m.group().substring(14));
        out = PHONE.matcher(out).replaceAll("$1****$2");
        out = EMAIL.matcher(out).replaceAll("$1***@$2");
        out = BANK_CARD.matcher(out).replaceAll("$1********$2");
        out = BEARER.matcher(out).replaceAll("$1***");
        return out;
    }

    public static boolean isSensitiveKey(String name) {
        if (name == null) {
            return false;
        }
        String n = name.toLowerCase(Locale.ROOT);
        for (String k : SENSITIVE_KEYS) {
            if (n.contains(k)) {
                return true;
            }
        }
        return false;
    }

    /** 字段值描述：敏感字段直接打码，其它值做文本脱敏。 */
    public static String describe(String name, Object value) {
        if (isSensitiveKey(name)) {
            return "***";
        }
        return describe(value);
    }

    public static String describe(Object value) {
        return describe(value, 0);
    }

    private static String describe(Object value, int depth) {
        if (value == null) {
            return "null";
        }
        if (value instanceof HttpServletRequest || value instanceof HttpServletResponse
                || value instanceof HttpSession || value instanceof Authentication
                || value instanceof java.security.Principal) {
            return null;
        }
        if (value instanceof MultipartFile f) {
            return "file(name=" + mask(safe(f.getOriginalFilename())) + ",size=" + f.getSize() + ")";
        }
        if (value instanceof CharSequence || value instanceof Number || value instanceof Boolean
                || value instanceof Enum<?> || value instanceof Temporal || value instanceof BigDecimal) {
            return truncate(mask(String.valueOf(value)));
        }
        if (value instanceof byte[] bytes) {
            return "bytes(" + bytes.length + ")";
        }
        if (depth >= 3) {
            return truncate(mask(String.valueOf(value)));
        }
        if (value instanceof Map<?, ?> map) {
            List<String> parts = new ArrayList<>();
            int n = 0;
            for (Map.Entry<?, ?> e : map.entrySet()) {
                if (n++ >= 12) {
                    parts.add("...");
                    break;
                }
                String k = String.valueOf(e.getKey());
                parts.add(k + "=" + describe(k, e.getValue()));
            }
            return "{" + String.join(", ", parts) + "}";
        }
        if (value instanceof Collection<?> col) {
            List<String> parts = new ArrayList<>();
            int n = 0;
            for (Object o : col) {
                if (n++ >= 8) {
                    parts.add("...");
                    break;
                }
                parts.add(describe(o, depth + 1));
            }
            return "[" + String.join(", ", parts) + "]";
        }
        if (value.getClass().isArray()) {
            int len = java.lang.reflect.Array.getLength(value);
            return "array(" + len + ")";
        }
        if (value.getClass().isRecord()) {
            List<String> parts = new ArrayList<>();
            for (RecordComponent rc : value.getClass().getRecordComponents()) {
                try {
                    Method accessor = rc.getAccessor();
                    accessor.setAccessible(true);
                    parts.add(rc.getName() + "=" + describe(rc.getName(), accessor.invoke(value)));
                } catch (Exception ignored) {
                    parts.add(rc.getName() + "=***");
                }
            }
            return "{" + String.join(", ", parts) + "}";
        }
        // 普通 POJO：toString 后按文本规则脱敏
        return truncate(mask(String.valueOf(value)));
    }

    public static String truncate(String s) {
        if (s == null) {
            return null;
        }
        return s.length() > MAX_TEXT ? s.substring(0, MAX_TEXT) + "..." : s;
    }

    public static String limit(String s) {
        if (s == null) {
            return null;
        }
        return s.length() > MAX_PARAM_TOTAL ? s.substring(0, MAX_PARAM_TOTAL) + "..." : s;
    }

    private static String safe(String s) {
        return s == null ? "" : s;
    }
}

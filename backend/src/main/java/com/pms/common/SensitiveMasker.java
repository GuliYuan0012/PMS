package com.pms.common;

import com.pms.audit.AuditMasker;
import java.util.List;
import java.util.Map;

/**
 * 列表 / 导出敏感字段脱敏的统一入口。
 *
 * <p>敏感字段清单：
 * <ul>
 *   <li>个人信息：phone / visitor_phone / owner_phone / lessee_phone / payer_phone / login_phone / contact_phone</li>
 *   <li>证件与账户：id_card / idCard / bank_card / bankCard</li>
 *   <li>凭据与密钥：password / token / secret / configValue</li>
 * </ul>
 * 列表与导出文件中的手机号统一输出 139****0001；证件/银行卡/邮箱等文本规则复用 {@link AuditMasker}。
 */
public final class SensitiveMasker {

    public static final List<String> SENSITIVE_FIELDS = List.of(
            "phone", "visitor_phone", "owner_phone", "lessee_phone", "payer_phone", "login_phone",
            "id_card", "idCard", "bank_card", "bankCard",
            "password", "token", "secret", "configValue");

    private SensitiveMasker() {
    }

    /** 手机号脱敏：11 位手机号保留前 3 后 4，其它文本按统一规则兜底。 */
    public static String phone(String value) {
        if (value == null || value.isBlank()) {
            return value;
        }
        String s = value.trim();
        if (s.matches("1[3-9]\\d{9}")) {
            return s.substring(0, 3) + "****" + s.substring(7);
        }
        // 非标准手机号（如历史 8~10 位测试号码）也按“首 3 + **** + 末 4”脱敏
        if (s.matches("\\d{7,20}")) {
            return s.substring(0, 3) + "****" + s.substring(s.length() - 4);
        }
        return AuditMasker.mask(s);
    }

    /** 任意文本脱敏（手机号/身份证/邮箱/银行卡/Bearer）。 */
    public static String text(String value) {
        return AuditMasker.mask(value);
    }

    /** 对列表行中的指定手机号字段就地脱敏。 */
    public static void maskRows(List<Map<String, Object>> rows, String... fields) {
        if (rows == null || fields == null) {
            return;
        }
        for (Map<String, Object> row : rows) {
            maskRow(row, fields);
        }
    }

    /** 对单行中的指定手机号字段就地脱敏。 */
    public static void maskRow(Map<String, Object> row, String... fields) {
        if (row == null || fields == null) {
            return;
        }
        for (String field : fields) {
            Object value = row.get(field);
            if (value instanceof String s && !s.isBlank()) {
                row.put(field, phone(s));
            }
        }
    }
}

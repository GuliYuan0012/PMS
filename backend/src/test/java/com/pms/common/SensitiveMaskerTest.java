package com.pms.common;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 列表/导出敏感字段脱敏统一入口。 */
class SensitiveMaskerTest {

    @Test
    @DisplayName("手机号保留前 3 后 4；空值安全；清单包含个人/证件/凭据字段")
    void phoneAndFields() {
        assertThat(SensitiveMasker.phone("13900001234")).isEqualTo("139****1234");
        assertThat(SensitiveMasker.phone("9787212249")).isEqualTo("978****2249");
        assertThat(SensitiveMasker.phone(" ")).isEqualTo(" ");
        assertThat(SensitiveMasker.phone(null)).isNull();
        assertThat(SensitiveMasker.SENSITIVE_FIELDS).contains(
                "phone", "visitor_phone", "owner_phone", "lessee_phone",
                "id_card", "bank_card", "password", "token", "secret", "configValue");
    }

    @Test
    @DisplayName("列表行脱敏：只处理指定手机号字段，其它字段不变")
    void maskRows() {
        Map<String, Object> row = new HashMap<>();
        row.put("phone", "13900001234");
        row.put("owner_phone", "13812345678");
        row.put("visitor_phone", "13700001111");
        row.put("name", "张三");
        row.put("amount", 100);
        List<Map<String, Object>> rows = new ArrayList<>();
        rows.add(row);

        SensitiveMasker.maskRows(rows, "phone", "visitor_phone");

        assertThat(row.get("phone")).isEqualTo("139****1234");
        assertThat(row.get("visitor_phone")).isEqualTo("137****1111");
        assertThat(row.get("owner_phone")).isEqualTo("13812345678");
        assertThat(row.get("name")).isEqualTo("张三");
        assertThat(row.get("amount")).isEqualTo(100);
    }

    @Test
    @DisplayName("文本规则：身份证/银行卡/邮箱复用 AuditMasker")
    void textRules() {
        assertThat(SensitiveMasker.text("身份证 110101199001011234")).contains("1101**********1234");
        assertThat(SensitiveMasker.text("邮箱 a@b.com")).isEqualTo("邮箱 a***@b.com");
        assertThat(SensitiveMasker.text(null)).isNull();
    }
}

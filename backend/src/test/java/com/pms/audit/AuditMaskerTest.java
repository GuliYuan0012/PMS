package com.pms.audit;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 脱敏规则集中配置（AuditMasker）单元测试。 */
class AuditMaskerTest {

    private record Req(String phone, String idCard, String password, String name) {
    }

    @Test
    @DisplayName("文本规则：手机号/身份证/邮箱/银行卡/Bearer 令牌")
    void maskTextRules() {
        String phone = AuditMasker.mask("联系 13900001111");
        assertThat(phone).contains("139****1111").doesNotContain("13900001111");

        String id = AuditMasker.mask("身份证 11010119900101123X 结束");
        assertThat(id).contains("1101**********123X").doesNotContain("11010119900101123X");

        assertThat(AuditMasker.mask("alice@example.com")).isEqualTo("a***@example.com");

        String bank = AuditMasker.mask("卡号 6222021234567890123");
        assertThat(bank).contains("6222").endsWith("0123").doesNotContain("6222021234567890123");

        assertThat(AuditMasker.mask("Authorization: Bearer abc.def.ghi")).isEqualTo("Authorization: Bearer ***");
        assertThat(AuditMasker.mask(null)).isNull();
        assertThat(AuditMasker.mask("普通文本")).isEqualTo("普通文本");
    }

    @Test
    @DisplayName("敏感字段名：密码/令牌/密钥/配置值/证件号整体打码")
    void sensitiveKeys() {
        assertThat(AuditMasker.describe("password", "p@ssw0rd")).isEqualTo("***");
        assertThat(AuditMasker.describe("configValue", "topsecret")).isEqualTo("***");
        assertThat(AuditMasker.describe("accessSecret", "xyz")).isEqualTo("***");
        assertThat(AuditMasker.describe("idCard", "11010119900101123X")).isEqualTo("***");
        assertThat(AuditMasker.describe("name", "张三")).isEqualTo("张三");
        assertThat(AuditMasker.isSensitiveKey("oldPassword")).isTrue();
        assertThat(AuditMasker.isSensitiveKey("name")).isFalse();
    }

    @Test
    @DisplayName("对象/Map 字段级脱敏：record 组件、Map 键、嵌套")
    void describeObjects() {
        Req req = new Req("13900001111", "11010119900101123X", "p@ssw0rd", "张三");
        String text = AuditMasker.describe("req", req);
        assertThat(text).contains("phone=139****1111").contains("idCard=***")
                .contains("password=***").contains("name=张三")
                .doesNotContain("13900001111").doesNotContain("p@ssw0rd").doesNotContain("11010119900101123X");

        Map<String, Object> map = new LinkedHashMap<>();
        map.put("phone", "13900002222");
        map.put("token", "tok-123");
        map.put("count", 3);
        String m = AuditMasker.describe("map", map);
        assertThat(m).contains("phone=139****2222").contains("token=***").contains("count=3")
                .doesNotContain("13900002222").doesNotContain("tok-123");
    }

    @Test
    @DisplayName("截断与空值安全")
    void truncation() {
        String longText = "a".repeat(500);
        assertThat(AuditMasker.truncate(longText)).hasSizeLessThanOrEqualTo(403).endsWith("...");
        assertThat(AuditMasker.describe("x", null)).isEqualTo("null");
    }
}

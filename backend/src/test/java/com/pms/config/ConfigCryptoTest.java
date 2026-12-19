package com.pms.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 敏感配置 AES-GCM 加解密。 */
class ConfigCryptoTest {

    @Test
    @DisplayName("加密后非明文、带 ENC: 前缀，可解密还原")
    void roundTrip() {
        ConfigCrypto crypto = new ConfigCrypto("unit-test-secret");
        String plain = "topsecret-value-123";
        String stored = crypto.encrypt(plain);
        assertThat(stored).startsWith("ENC:").doesNotContain(plain);
        assertThat(crypto.decrypt(stored)).isEqualTo(plain);
        // 同一明文两次加密结果不同（随机 IV）
        assertThat(crypto.encrypt(plain)).isNotEqualTo(stored);
    }

    @Test
    @DisplayName("非密文存量值原样返回；null 安全")
    void plainCompatibility() {
        ConfigCrypto crypto = new ConfigCrypto("unit-test-secret");
        assertThat(crypto.decrypt("5")).isEqualTo("5");
        assertThat(crypto.encrypt(null)).isNull();
        assertThat(crypto.decrypt(null)).isNull();
    }
}

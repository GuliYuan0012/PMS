package com.pms.sms;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 短信发送实现：空实现默认跳过；日志实现模拟成功并脱敏手机号。 */
class SmsSenderTest {

    @Test
    @DisplayName("NoopSmsSender：返回 SKIPPED，不真正发送")
    void noopSkips() {
        SmsSendResult r = new NoopSmsSender().send("13900000000", "内容");
        assertThat(r.skipped()).isTrue();
        assertThat(r.success()).isFalse();
        assertThat(r.message()).contains("未开启");
    }

    @Test
    @DisplayName("LogSmsSender：返回成功；手机号日志脱敏")
    void logSends() {
        SmsSendResult r = new LogSmsSender().send("13900000000", "内容");
        assertThat(r.success()).isTrue();
        assertThat(r.skipped()).isFalse();
        assertThat(LogSmsSender.mask("13900000000")).isEqualTo("139****0000");
        assertThat(LogSmsSender.mask(null)).isEqualTo("***");
    }
}

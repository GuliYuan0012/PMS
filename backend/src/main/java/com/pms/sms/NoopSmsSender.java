package com.pms.sms;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** 空实现：默认开启（app.sms.enabled=false），不真正发送，只返回 SKIPPED。 */
@Component
@ConditionalOnProperty(prefix = "app.sms", name = "enabled", havingValue = "false", matchIfMissing = true)
public class NoopSmsSender implements SmsSender {

    @Override
    public SmsSendResult send(String phone, String content) {
        return SmsSendResult.skipped("短信通道未开启（app.sms.enabled=false），已跳过发送");
    }
}

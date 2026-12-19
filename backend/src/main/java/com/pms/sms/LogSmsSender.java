package com.pms.sms;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * 日志实现：app.sms.enabled=true 时启用，把短信内容打到日志（手机号脱敏），用于联调。
 *
 * <p>真正接入网关时替换本实现即可；密钥只从环境变量读取，不写库。
 */
@Component
@ConditionalOnProperty(prefix = "app.sms", name = "enabled", havingValue = "true")
public class LogSmsSender implements SmsSender {

    private static final Logger log = LoggerFactory.getLogger(LogSmsSender.class);

    @Override
    public SmsSendResult send(String phone, String content) {
        log.info("[SMS-LOG] 模拟发送短信 phone={} content={}", mask(phone), content);
        return SmsSendResult.ok("日志实现：模拟发送成功");
    }

    /** 手机号脱敏：138****8000。 */
    public static String mask(String phone) {
        if (phone == null || phone.length() < 7) {
            return "***";
        }
        return phone.substring(0, 3) + "****" + phone.substring(phone.length() - 4);
    }
}

package com.pms.sms;

/**
 * 外部短信通道抽象。
 *
 * <p>实现由 {@code app.sms.enabled} 开关决定：
 * <ul>
 *   <li>{@code false}（默认）→ {@link NoopSmsSender}：空实现，不真正发送；</li>
 *   <li>{@code true} → {@link LogSmsSender}：日志实现，记录内容用于联调。</li>
 * </ul>
 * 后续接入真实网关（阿里云/腾讯云等）时新增实现即可，调用方无需改动；
 * 真实网关的密钥只从环境变量注入，禁止入库。
 */
public interface SmsSender {

    /**
     * 发送短信。
     *
     * @param phone   接收手机号
     * @param content 短信内容
     * @return 发送结果；实现方不应抛异常，异常由调用方兜底
     */
    SmsSendResult send(String phone, String content);
}

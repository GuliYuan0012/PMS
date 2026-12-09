package com.pms.config;

import com.pms.service.PaymentOrderService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 每 10 分钟扫描一次，取消超过 48 小时未确认的订单。 */
@Component
public class PaymentExpireJob {

    private static final Logger log = LoggerFactory.getLogger(PaymentExpireJob.class);

    private final PaymentOrderService paymentOrderService;

    public PaymentExpireJob(PaymentOrderService paymentOrderService) {
        this.paymentOrderService = paymentOrderService;
    }

    @Scheduled(fixedRate = 600_000)
    public void run() {
        try {
            int canceled = paymentOrderService.expireStale();
            if (canceled > 0) {
                log.info("[定时任务] 取消超时订单 {} 笔", canceled);
            }
        } catch (Exception ex) {
            log.error("[定时任务] 清理超时订单失败", ex);
        }
    }
}
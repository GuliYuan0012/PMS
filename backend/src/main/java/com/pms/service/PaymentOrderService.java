package com.pms.service;

import com.pms.dto.response.PageResult;
import com.pms.dto.response.PaymentResponse;

public interface PaymentOrderService {

    PaymentResponse createIntent(Long billId, String channel);

    PaymentResponse confirm(Long id);

    PaymentResponse reject(Long id, String reason);

    PaymentResponse complete(Long id);

    PaymentResponse cancel(Long id);

    PaymentResponse detail(Long id);

    PageResult<PaymentResponse> myOrders(int page, int pageSize, String role);

    /** 供定时任务调用：取消超过 48 小时未确认的意向单。 */
    int expireStale();
}
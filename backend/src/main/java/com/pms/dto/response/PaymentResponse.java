package com.pms.dto.response;

import com.pms.entity.Payment;
import java.time.LocalDateTime;

public record PaymentResponse(
        Long id,
        Long billId,
        Long payerId,
        String channel,
        Long amountFen,
        String status,
        String remark,
        LocalDateTime confirmedAt,
        LocalDateTime completedAt,
        LocalDateTime createdAt
) {
    public static PaymentResponse of(Payment p) {
        return new PaymentResponse(p.getId(), p.getBillId(), p.getPayerId(), p.getChannel(), p.getAmountFen(),
                p.getStatus(), p.getRemark(), p.getConfirmedAt(), p.getCompletedAt(), p.getCreatedAt());
    }
}
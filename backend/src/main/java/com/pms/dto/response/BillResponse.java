package com.pms.dto.response;

import com.pms.entity.Bill;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** 账单出参。 */
public record BillResponse(
        Long id,
        Long houseId,
        Long feeItemId,
        String feeName,
        String period,
        Long amountFen,
        Long paidFen,
        LocalDate dueDate,
        String status,
        LocalDateTime createdAt
) {
    public static BillResponse of(Bill b) {
        return of(b, null);
    }

    public static BillResponse of(Bill b, String feeName) {
        return new BillResponse(b.getId(), b.getHouseId(), b.getFeeItemId(), feeName, b.getPeriod(),
                b.getAmountFen(), b.getPaidFen(), b.getDueDate(), b.getStatus(), b.getCreatedAt());
    }

    /** 是否可缴费：只有 UNPAID / PARTIAL 状态。 */
    public boolean payable() {
        return "PENDING".equals(status) || "PARTIAL".equals(status) || "OVERDUE".equals(status);
    }
}
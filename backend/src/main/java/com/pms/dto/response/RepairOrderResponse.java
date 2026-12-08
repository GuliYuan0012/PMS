package com.pms.dto.response;

import com.pms.entity.RepairOrder;
import java.time.LocalDateTime;

/** 工单出参，不含任何内部字段。 */
public record RepairOrderResponse(
        Long id,
        Long houseId,
        Long creatorId,
        String category,
        String description,
        String urgency,
        String status,
        Long assigneeId,
        LocalDateTime createdAt
) {
    public static RepairOrderResponse of(RepairOrder o) {
        return new RepairOrderResponse(o.getId(), o.getHouseId(), o.getCreatorId(), o.getCategory(),
                o.getDescription(), o.getUrgency(), o.getStatus(), o.getAssigneeId(), o.getCreatedAt());
    }
}
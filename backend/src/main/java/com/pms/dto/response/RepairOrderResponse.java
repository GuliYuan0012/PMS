package com.pms.dto.response;

import com.pms.entity.RepairOrder;
import java.time.LocalDateTime;

/**
 * 工单出参。
 *
 * <p>只返回卖家**等级**（如"优秀"），不返回精确分数——防止作弊者用分数反推排名。
 */
public record RepairOrderResponse(
        Long id,
        Long houseId,
        Long creatorId,
        String category,
        String description,
        String urgency,
        String status,
        Long assigneeId,
        String sellerLevel,
        Long materialFeeFen,
        LocalDateTime createdAt
) {
    public static RepairOrderResponse of(RepairOrder o, String sellerLevel, Long materialFeeFen) {
        return new RepairOrderResponse(o.getId(), o.getHouseId(), o.getCreatorId(), o.getCategory(),
                o.getDescription(), o.getUrgency(), o.getStatus(), o.getAssigneeId(),
                sellerLevel, materialFeeFen, o.getCreatedAt());
    }
}
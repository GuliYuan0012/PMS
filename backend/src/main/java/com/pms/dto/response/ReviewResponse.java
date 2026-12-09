package com.pms.dto.response;

import com.pms.entity.RepairReview;
import java.time.LocalDateTime;

public record ReviewResponse(
        Long id,
        Long orderId,
        Long reviewerId,
        Long workerId,
        Integer rating,
        String content,
        LocalDateTime createdAt
) {
    public static ReviewResponse of(RepairReview r) {
        return new ReviewResponse(r.getId(), r.getOrderId(), r.getReviewerId(), r.getWorkerId(),
                r.getRating(), r.getContent(), r.getCreatedAt());
    }
}
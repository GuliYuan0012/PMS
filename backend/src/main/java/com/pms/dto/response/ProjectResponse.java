package com.pms.dto.response;

import com.pms.entity.Project;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 小区出参。 */
public record ProjectResponse(
        Long id,
        String name,
        String address,
        BigDecimal area,
        Integer buildingCount,
        String propertyCompany,
        String contactName,
        String contactPhone,
        String status,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
    public static ProjectResponse of(Project p) {
        return new ProjectResponse(p.getId(), p.getName(), p.getAddress(), p.getArea(),
                p.getBuildingCount(), p.getPropertyCompany(), p.getContactName(),
                p.getContactPhone(), p.getStatus(), p.getCreatedAt(), p.getUpdatedAt());
    }
}
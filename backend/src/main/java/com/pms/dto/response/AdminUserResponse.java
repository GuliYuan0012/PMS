package com.pms.dto.response;

import com.pms.common.SensitiveMasker;
import com.pms.entity.SysUser;
import java.time.LocalDateTime;

/** 管理端用户出参（绝不包含密码）。 */
public record AdminUserResponse(
        Long id,
        String phone,
        String realName,
        String userType,
        String staffRole,
        String status,
        LocalDateTime createdAt
) {
    public static AdminUserResponse of(SysUser u) {
        return new AdminUserResponse(u.getId(), SensitiveMasker.phone(u.getPhone()), u.getRealName(), u.getUserType(),
                u.getStaffRole(), u.getStatus(), u.getCreatedAt());
    }
}
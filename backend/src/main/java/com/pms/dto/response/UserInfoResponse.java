package com.pms.dto.response;

import java.util.List;

/**
 * 当前用户信息（只暴露必要字段，**绝不含密码哈希**）。
 */
public record UserInfoResponse(
        Long id,
        String phone,
        String realName,
        String userType,
        String role,
        String status,
        List<String> permissions
) {
}
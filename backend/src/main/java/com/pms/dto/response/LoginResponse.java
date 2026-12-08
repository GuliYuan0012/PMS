package com.pms.dto.response;

/**
 * 登录成功响应。
 */
public record LoginResponse(
        String token,
        String tokenType,
        long expiresInSeconds,
        UserInfoResponse user
) {
}
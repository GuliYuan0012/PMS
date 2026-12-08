package com.pms.service;

import com.pms.dto.request.LoginRequest;
import com.pms.dto.request.RegisterRequest;
import com.pms.dto.response.LoginResponse;
import com.pms.dto.response.UserInfoResponse;

/**
 * 认证业务接口。
 */
public interface AuthService {

    /** 注册住户账号，成功返回用户信息（不含令牌）。 */
    UserInfoResponse register(RegisterRequest request);

    /** 登录，成功返回 JWT 与用户信息。 */
    LoginResponse login(LoginRequest request);

    /** 按用户 ID 查当前信息，用于 /api/auth/me。 */
    UserInfoResponse currentUser(Long userId);
}

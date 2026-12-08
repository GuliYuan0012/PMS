package com.pms.security;

/**
 * 当前登录人，作为 Spring Security 的 principal 放入上下文。
 *
 * <p>只放鉴权必需的最小信息；权限点通过 authorities 携带。
 */
public record UserPrincipal(Long userId, String phone, String userType, String staffRole) {

    /** 映射到 role_permissions 表中的基础角色。 */
    public String role() {
        return switch (userType) {
            case "STAFF" -> "STAFF";
            case "ADMIN" -> "ADMIN";
            default -> "RESIDENT";
        };
    }
}

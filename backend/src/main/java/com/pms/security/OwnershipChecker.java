package com.pms.security;

import com.pms.common.BizException;
import com.pms.common.ErrorCode;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/**
 * 数据权限校验器（Service 层使用）。
 *
 * <p>接口级权限由 {@code @PreAuthorize} 控制，**数据级归属**必须在这里再校验一次：
 * 例如修改账单/工单前，确认其所属房屋或创建人是当前登录人，否则抛
 * {@code BizException(1003)}。防止"有接口权限就能操作别人的数据"。
 */
@Component
public class OwnershipChecker {

    /** 当前登录人 id；未登录抛 401 业务异常。 */
    public Long currentUserId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof UserPrincipal principal)) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        return principal.userId();
    }

    /**
     * 要求资源归属当前登录人。
     *
     * @param ownerId 资源所有者 id（如工单创建人、账单所属业主）
     */
    public void assertOwner(Long ownerId) {
        if (ownerId == null || !ownerId.equals(currentUserId())) {
            throw new BizException(ErrorCode.FORBIDDEN, "无权操作他人的数据");
        }
    }
}
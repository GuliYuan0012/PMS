package com.pms.service;

import com.pms.audit.Audit;
import com.pms.common.BizException;
import com.pms.common.ErrorCode;
import com.pms.dto.response.AdminUserResponse;
import com.pms.dto.response.PageResult;
import com.pms.entity.SysUser;
import com.pms.repository.SysUserRepository;
import com.pms.security.OwnershipChecker;
import com.pms.security.UserStatusCache;
import java.util.Set;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 用户管理（管理端）。 */
@Service
public class AdminUserService {

    private static final Set<String> ALLOWED_STATUS = Set.of("ACTIVE", "DISABLED", "LOCKED");

    private final SysUserRepository userRepository;
    private final OwnershipChecker ownershipChecker;
    private final AuditLogService auditLogService;
    private final UserStatusCache userStatusCache;

    public AdminUserService(SysUserRepository userRepository,
                            OwnershipChecker ownershipChecker,
                            AuditLogService auditLogService,
                            UserStatusCache userStatusCache) {
        this.userRepository = userRepository;
        this.ownershipChecker = ownershipChecker;
        this.auditLogService = auditLogService;
        this.userStatusCache = userStatusCache;
    }

    @Transactional(readOnly = true)
    public PageResult<AdminUserResponse> list(int page, int pageSize, String keyword, String userType, String status) {
        int p = page < 1 ? 1 : page;
        int size = pageSize < 1 ? 20 : Math.min(pageSize, 50);
        var result = userRepository.search(blank(keyword), blank(userType), blank(status),
                PageRequest.of(p - 1, size, Sort.by(Sort.Direction.DESC, "id")));
        return PageResult.of(result, AdminUserResponse::of);
    }

    /** 启用/禁用账号，写审计日志。 */
    @Transactional(rollbackFor = Exception.class)
    @Audit(module = "user", action = "USER_STATUS_UPDATE", target = "sys_user")
    public AdminUserResponse updateStatus(Long id, String status) {
        if (status == null || !ALLOWED_STATUS.contains(status)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "状态只能是 ACTIVE / DISABLED / LOCKED");
        }
        SysUser user = userRepository.findById(id)
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, "用户不存在"));
        Long actor = ownershipChecker.currentUserId();
        if (user.getId().equals(actor)) {
            throw new BizException(ErrorCode.BUSINESS_RULE, "不能修改自己的账号状态");
        }
        if ("ADMIN".equals(user.getUserType()) && !isAdmin()) {
            throw new BizException(ErrorCode.FORBIDDEN, "只有系统管理员能操作管理员账号");
        }
        user.setStatus(status);
        userRepository.save(user);
        // 账号状态变化立即失效状态缓存，旧令牌下一次请求即被拦截
        userStatusCache.evict(id);
        return AdminUserResponse.of(user);
    }

    private boolean isAdmin() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || auth.getAuthorities() == null) {
            return false;
        }
        return auth.getAuthorities().stream().anyMatch(a -> "ADMIN".equals(a.getAuthority()));
    }

    private String blank(String v) {
        return (v == null || v.isBlank()) ? null : v;
    }
}
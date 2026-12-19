package com.pms.service.impl;

import com.pms.common.BizException;
import com.pms.common.ErrorCode;
import com.pms.dto.request.LoginRequest;
import com.pms.dto.request.RegisterRequest;
import com.pms.dto.response.LoginResponse;
import com.pms.dto.response.UserInfoResponse;
import com.pms.entity.SysUser;
import com.pms.repository.RolePermissionRepository;
import com.pms.repository.SysUserRepository;
import com.pms.security.JwtTokenProvider;
import com.pms.security.OwnershipChecker;
import com.pms.security.UserPrincipal;
import com.pms.service.AuditLogService;
import com.pms.service.ConfigService;
import com.pms.service.LoginLogService;
import com.pms.service.AuthService;
import java.time.LocalDateTime;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 认证业务实现。
 *
 * <p>安全约定：
 * <ul>
 *   <li>密码只以 BCrypt 哈希落库，任何出参都不含密码字段</li>
 *   <li>登录失败统一提示"学号或密码错误"，不区分"账号不存在"与"密码错误"</li>
 *   <li>禁用/锁定账号不可登录</li>
 * </ul>
 */
@Service
public class AuthServiceImpl implements AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthServiceImpl.class);

    /** 统一失败文案，防止账号枚举。 */
    private static final String LOGIN_FAILED = "学号或密码错误";

    /** 连续失败上限与锁定时长（分钟）。 */
    private static final int MAX_FAILURES = 5;
    private static final int LOCK_MINUTES = 10;

    private final SysUserRepository userRepository;
    private final RolePermissionRepository permissionRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenProvider tokenProvider;
    private final OwnershipChecker ownershipChecker;
    private final AuditLogService auditLogService;
    private final ConfigService configService;
    private final LoginLogService loginLogService;

    public AuthServiceImpl(SysUserRepository userRepository,
                           RolePermissionRepository permissionRepository,
                           PasswordEncoder passwordEncoder,
                           JwtTokenProvider tokenProvider,
                           OwnershipChecker ownershipChecker,
                           AuditLogService auditLogService,
                           ConfigService configService,
                           LoginLogService loginLogService) {
        this.userRepository = userRepository;
        this.permissionRepository = permissionRepository;
        this.passwordEncoder = passwordEncoder;
        this.tokenProvider = tokenProvider;
        this.ownershipChecker = ownershipChecker;
        this.auditLogService = auditLogService;
        this.configService = configService;
        this.loginLogService = loginLogService;
    }

    @Override
    @Transactional
    public UserInfoResponse register(RegisterRequest request) {
        if (userRepository.existsByPhone(request.phone())) {
            throw new BizException(ErrorCode.STATE_CONFLICT, "该学号已注册");
        }
        SysUser user = new SysUser();
        user.setPhone(request.phone());
        user.setRealName(request.realName());
        user.setPassword(passwordEncoder.encode(request.password()));
        // 注册一律为住户（student），员工与超管只能由超管创建
        user.setUserType("RESIDENT");
        user.setStatus("ACTIVE");
        SysUser saved = userRepository.save(user);
        log.info("新用户注册: id={}, phone={}", saved.getId(), saved.getPhone());
        auditLogService.record(saved.getId(), "USER_REGISTER", "sys_user:" + saved.getId(), "phone=" + saved.getPhone() + ",role=RESIDENT");
        return toUserInfo(saved);
    }

    @Override
    @Transactional(noRollbackFor = BizException.class)
    public LoginResponse login(LoginRequest request) {
        SysUser user = userRepository.findByPhone(request.phone()).orElse(null);
        if (user == null) {
            // 登录日志只记手机号（用户名），绝不记录密码
            loginLogService.record(null, request.phone(), "FAIL", "账号不存在");
            throw new BizException(ErrorCode.UNAUTHORIZED, LOGIN_FAILED);
        }

        // 防刷参数来自 sys_config（修改即时生效），代码常量仅作默认值兜底
        int maxFailures = configService.getInt("security.login.max-failures", MAX_FAILURES);
        int lockMinutes = configService.getInt("security.login.lock-minutes", LOCK_MINUTES);

        // 锁定期内直接拒绝
        if (user.getLockedUntil() != null
                && user.getLockedUntil().isAfter(java.time.LocalDateTime.now())) {
            log.warn("登录被拒（账号锁定中）: phone={}", request.phone());
            auditLogService.record(user.getId(), "LOGIN_FAIL", "sys_user:" + user.getId(), "账号锁定中");
            loginLogService.record(user.getId(), request.phone(), "LOCKED", "账号锁定中");
            throw new BizException(ErrorCode.ACCOUNT_DISABLED, "账号已锁定，请 " + lockMinutes + " 分钟后再试");
        }

        // 账号不存在与密码错误返回同一句，避免被用来探测账号
        if (!passwordEncoder.matches(request.password(), user.getPassword())) {
            int failed = (user.getFailedAttempts() == null ? 0 : user.getFailedAttempts()) + 1;
            if (failed >= maxFailures) {
                user.setFailedAttempts(0);
                user.setLockedUntil(java.time.LocalDateTime.now().plusMinutes(lockMinutes));
                log.warn("登录失败达上限，锁定账号: phone={}", request.phone());
            } else {
                user.setFailedAttempts(failed);
                log.warn("登录失败（密码错误）: phone={}, 已失败 {} 次", request.phone(), failed);
            }
            userRepository.save(user);
            auditLogService.record(user.getId(), "LOGIN_FAIL", "sys_user:" + user.getId(), "密码错误");
            boolean lockedNow = failed >= maxFailures;
            loginLogService.record(user.getId(), request.phone(), lockedNow ? "LOCKED" : "FAIL",
                    lockedNow ? "连续失败达上限，账号已锁定" : "密码错误");
            throw new BizException(ErrorCode.UNAUTHORIZED, LOGIN_FAILED);
        }
        if (!"ACTIVE".equals(user.getStatus())) {
            log.warn("登录被拒（账号状态={}）: phone={}", user.getStatus(), request.phone());
            auditLogService.record(user.getId(), "LOGIN_FAIL", "sys_user:" + user.getId(), "账号状态=" + user.getStatus());
            loginLogService.record(user.getId(), request.phone(), "FAIL", "账号已禁用");
            throw new BizException(ErrorCode.ACCOUNT_DISABLED, "账号已被禁用，请联系管理员");
        }

        // 登录成功清零失败计数
        if (user.getFailedAttempts() != null && user.getFailedAttempts() > 0) {
            user.setFailedAttempts(0);
            userRepository.save(user);
        }

        UserPrincipal principal = new UserPrincipal(
                user.getId(), user.getPhone(), user.getUserType(), user.getStaffRole());
        String token = tokenProvider.createToken(principal);
        log.info("登录成功: id={}, phone={}, userType={}", user.getId(), user.getPhone(), user.getUserType());
        auditLogService.record(user.getId(), "LOGIN_SUCCESS", "sys_user:" + user.getId(), "phone=" + user.getPhone());
        loginLogService.record(user.getId(), user.getPhone(), "SUCCESS", "登录成功");
        return new LoginResponse(token, "Bearer", tokenProvider.getExpireSeconds(), toUserInfo(user));
    }

    @Override
    @Transactional(readOnly = true)
    public UserInfoResponse currentUser(Long userId) {
        // 数据权限：只允许查询当前登录人自己的信息
        ownershipChecker.assertOwner(userId);
        SysUser user = userRepository.findById(userId)
                .orElseThrow(() -> new BizException(ErrorCode.UNAUTHORIZED, "用户不存在或已注销"));
        return toUserInfo(user);
    }

    /** Entity 转出参 DTO，确保不泄露密码。 */
    private UserInfoResponse toUserInfo(SysUser user) {
        String role = switch (user.getUserType()) {
            case "STAFF" -> "STAFF";
            case "ADMIN" -> "ADMIN";
            default -> "RESIDENT";
        };
        List<String> permissions = permissionRepository.findCodesByRole(role);
        return new UserInfoResponse(
                user.getId(),
                user.getPhone(),
                user.getRealName(),
                user.getUserType(),
                role,
                user.getStatus(),
                permissions);
    }
}

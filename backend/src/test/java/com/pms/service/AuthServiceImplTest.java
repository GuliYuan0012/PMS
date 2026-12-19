package com.pms.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.pms.common.BizException;
import com.pms.dto.request.LoginRequest;
import com.pms.dto.request.RegisterRequest;
import com.pms.dto.response.LoginResponse;
import com.pms.dto.response.UserInfoResponse;
import com.pms.entity.SysUser;
import com.pms.repository.RolePermissionRepository;
import com.pms.repository.SysUserRepository;
import com.pms.security.JwtTokenProvider;
import com.pms.security.OwnershipChecker;
import com.pms.service.impl.AuthServiceImpl;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

@ExtendWith(MockitoExtension.class)
class AuthServiceImplTest {

    private static final String SECRET = "test-secret-key-must-be-at-least-32-bytes-long";

    @Mock
    private SysUserRepository userRepository;

    @Mock
    private RolePermissionRepository permissionRepository;

    @Mock
    private OwnershipChecker ownershipChecker;

    private PasswordEncoder passwordEncoder;
    private JwtTokenProvider tokenProvider;
    private AuthServiceImpl authService;

    @BeforeEach
    void setUp() {
        passwordEncoder = new BCryptPasswordEncoder(4);
        tokenProvider = new JwtTokenProvider(SECRET, 120);
        com.pms.service.ConfigService configService = org.mockito.Mockito.mock(com.pms.service.ConfigService.class);
        org.mockito.Mockito.lenient().when(configService.getInt(org.mockito.ArgumentMatchers.anyString(),
                        org.mockito.ArgumentMatchers.anyInt()))
                .thenAnswer(inv -> inv.getArgument(1));
        authService = new AuthServiceImpl(userRepository, permissionRepository, passwordEncoder, tokenProvider, ownershipChecker,
                org.mockito.Mockito.mock(com.pms.service.AuditLogService.class), configService,
                org.mockito.Mockito.mock(com.pms.service.LoginLogService.class));
    }

    private SysUser user(String phone, String rawPassword, String status) {
        SysUser u = new SysUser();
        u.setId(1L);
        u.setPhone(phone);
        u.setRealName("测试住户");
        u.setPassword(passwordEncoder.encode(rawPassword));
        u.setUserType("RESIDENT");
        u.setStatus(status);
        return u;
    }

    @Test
    @DisplayName("注册：密码以 BCrypt 存储，角色固定为 RESIDENT")
    void registerEncodesPasswordAndAssignsResidentRole() {
        when(userRepository.existsByPhone("2024001")).thenReturn(false);
        when(userRepository.save(any(SysUser.class))).thenAnswer(inv -> {
            SysUser u = inv.getArgument(0);
            u.setId(10L);
            return u;
        });
        when(permissionRepository.findCodesByRole("RESIDENT")).thenReturn(List.of("auth:login", "order:submit"));

        UserInfoResponse res = authService.register(new RegisterRequest("2024001", "测试住户", "abc12345"));

        ArgumentCaptor<SysUser> captor = ArgumentCaptor.forClass(SysUser.class);
        verify(userRepository).save(captor.capture());
        SysUser saved = captor.getValue();
        assertThat(saved.getPassword()).startsWith("$2");
        assertThat(saved.getPassword()).isNotEqualTo("abc12345");
        assertThat(saved.getUserType()).isEqualTo("RESIDENT");
        assertThat(saved.getStatus()).isEqualTo("ACTIVE");
        assertThat(res.permissions()).contains("auth:login");
    }

    @Test
    @DisplayName("注册：学号重复时拒绝")
    void registerRejectsDuplicatePhone() {
        when(userRepository.existsByPhone("2024001")).thenReturn(true);

        assertThatThrownBy(() -> authService.register(new RegisterRequest("2024001", "测试住户", "abc12345")))
                .isInstanceOf(BizException.class)
                .hasMessage("该学号已注册");
        verify(userRepository, never()).save(any());
    }

    @Test
    @DisplayName("登录：成功返回令牌与权限点，且不含密码")
    void loginReturnsTokenAndPermissions() {
        when(userRepository.findByPhone("2024001")).thenReturn(Optional.of(user("2024001", "abc12345", "ACTIVE")));
        when(permissionRepository.findCodesByRole("RESIDENT")).thenReturn(List.of("auth:login", "bill:read"));

        LoginResponse res = authService.login(new LoginRequest("2024001", "abc12345"));

        assertThat(res.token()).isNotBlank();
        assertThat(res.tokenType()).isEqualTo("Bearer");
        assertThat(res.expiresInSeconds()).isEqualTo(7200);
        assertThat(res.user().permissions()).contains("bill:read");
        assertThat(tokenProvider.parse(res.token()).userId()).isEqualTo(1L);
    }

    @Test
    @DisplayName("登录：密码错误与账号不存在返回同一句提示")
    void loginFailureMessageIsUniform() {
        when(userRepository.findByPhone("2024001")).thenReturn(Optional.of(user("2024001", "abc12345", "ACTIVE")));
        when(userRepository.findByPhone("9999999")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> authService.login(new LoginRequest("2024001", "wrong123")))
                .isInstanceOf(BizException.class)
                .hasMessage("学号或密码错误");
        assertThatThrownBy(() -> authService.login(new LoginRequest("9999999", "abc12345")))
                .isInstanceOf(BizException.class)
                .hasMessage("学号或密码错误");
    }

    @Test
    @DisplayName("登录：禁用账号不可登录")
    void loginRejectsDisabledUser() {
        when(userRepository.findByPhone("2024001")).thenReturn(Optional.of(user("2024001", "abc12345", "DISABLED")));

        assertThatThrownBy(() -> authService.login(new LoginRequest("2024001", "abc12345")))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("账号已被禁用");
    }

    @Test
    @DisplayName("当前用户：查不到时抛业务异常")
    void currentUserNotFound() {
        when(userRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> authService.currentUser(99L))
                .isInstanceOf(BizException.class);
    }

    @Test
    @DisplayName("JWT：被篡改的令牌解析失败")
    void tamperedTokenIsRejected() {
        String token = tokenProvider.createToken(
                new com.pms.security.UserPrincipal(1L, "2024001", "RESIDENT", null));
        assertThat(tokenProvider.parse(token)).isNotNull();
        assertThat(tokenProvider.parse(token + "x")).isNull();
        assertThat(tokenProvider.parse("not-a-token")).isNull();
    }
}

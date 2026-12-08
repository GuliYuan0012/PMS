package com.pms.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pms.common.BizException;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * 数据权限校验器测试：service 层靠它防止"有接口权限就能改别人的数据"。
 */
class OwnershipCheckerTest {

    private final OwnershipChecker checker = new OwnershipChecker();

    private void loginAs(Long userId) {
        UserPrincipal principal = new UserPrincipal(userId, "2024001", "RESIDENT", null);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, List.of()));
    }

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("本人数据：校验通过")
    void ownerPasses() {
        loginAs(7L);
        assertThatCode(() -> checker.assertOwner(7L)).doesNotThrowAnyException();
        assertThat(checker.currentUserId()).isEqualTo(7L);
    }

    @Test
    @DisplayName("改别人的数据：抛 BizException(code=1003)")
    void otherOwnerRejected() {
        loginAs(7L);
        assertThatThrownBy(() -> checker.assertOwner(8L))
                .isInstanceOf(BizException.class)
                .satisfies(ex -> {
                    BizException biz = (BizException) ex;
                    assertThat(biz.getCode()).isEqualTo(1003);
                    assertThat(biz.getHttpStatus()).isEqualTo(403);
                });
    }

    @Test
    @DisplayName("未登录：抛 BizException(code=1002)")
    void unauthenticatedRejected() {
        assertThatThrownBy(() -> checker.currentUserId())
                .isInstanceOf(BizException.class)
                .satisfies(ex -> assertThat(((BizException) ex).getCode()).isEqualTo(1002));
    }
}

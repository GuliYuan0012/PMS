package com.pms.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

/** 审计脱敏与失败容错。 */
class AuditLogServiceTest {

    @Test
    @DisplayName("手机号中间 4 位打码")
    void maskPhone() {
        assertThat(AuditLogService.mask("联系住户 13800138000 请回电"))
                .isEqualTo("联系住户 138****8000 请回电");
    }

    @Test
    @DisplayName("18 位身份证号保留前 4 后 4")
    void maskIdCard() {
        assertThat(AuditLogService.mask("身份证 110101199001011234"))
                .isEqualTo("身份证 1101**********1234");
    }

    @Test
    @DisplayName("普通文本不变；null 仍为 null")
    void maskPlainText() {
        assertThat(AuditLogService.mask("正常文本 12345")).isEqualTo("正常文本 12345");
        assertThat(AuditLogService.mask(null)).isNull();
    }

    @Test
    @DisplayName("审计写入失败不抛异常（不阻断主流程）")
    void auditFailureDoesNotThrow() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.update(anyString(), any(Object[].class))).thenThrow(new RuntimeException("db down"));
        AuditLogService service = new AuditLogService(jdbc);
        assertThatCode(() -> service.record(1L, "TEST", "target", "detail 13800138000"))
                .doesNotThrowAnyException();
    }
}

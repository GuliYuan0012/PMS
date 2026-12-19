package com.pms.service;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

/** 通知写入失败不阻断主流程。 */
class NotificationServiceTest {

    @Test
    @DisplayName("JDBC 抛异常时 notify 不向外抛")
    void writeFailureIsSwallowed() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.update(anyString(), any(Object[].class))).thenThrow(new RuntimeException("db down"));
        NotificationService service = new NotificationService(jdbc);
        assertThatCode(() -> service.notify(1L, "BILL", "标题", "内容", 1L)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("接收人为空直接跳过")
    void nullUserSkipped() {
        NotificationService service = new NotificationService(mock(JdbcTemplate.class));
        assertThatCode(() -> service.notify(null, "BILL", "标题", "内容", 1L)).doesNotThrowAnyException();
    }
}

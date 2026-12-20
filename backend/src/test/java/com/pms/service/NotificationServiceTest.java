package com.pms.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.pms.sms.SmsDispatchService;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;

/** 统一通知服务：send/sendBatch、枚举类型、失败不阻断、批量隔离。 */
class NotificationServiceTest {

    @Test
    @DisplayName("send：写 notification 表并按类型派发外部通道（枚举 code 传给短信）")
    void sendWritesAndDispatches() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.update(anyString(), any(Object[].class))).thenReturn(1);
        when(jdbc.queryForObject(anyString(), eq(Long.class))).thenReturn(7L);
        SmsDispatchService dispatch = mock(SmsDispatchService.class);
        NotificationService service = new NotificationService(jdbc, dispatch);

        service.send(1L, NotificationType.BILL, "新账单", "应缴 100 元", 9L);

        verify(jdbc).update(contains("insert into notification"), any(Object[].class));
        verify(dispatch).dispatch(7L, 1L, "BILL", "新账单", "应缴 100 元");
    }

    @Test
    @DisplayName("JDBC 插入失败：send 不向外抛，也不派发外部通道")
    void writeFailureIsSwallowed() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.update(anyString(), any(Object[].class))).thenThrow(new RuntimeException("db down"));
        SmsDispatchService dispatch = mock(SmsDispatchService.class);
        NotificationService service = new NotificationService(jdbc, dispatch);

        assertThatCode(() -> service.send(1L, NotificationType.BILL, "标题", "内容", 1L))
                .doesNotThrowAnyException();
        verifyNoInteractions(dispatch);
    }

    @Test
    @DisplayName("外部通道派发抛异常：不影响站内通知写入，也不向外抛")
    void smsDispatchFailureIsSwallowed() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.update(anyString(), any(Object[].class))).thenReturn(1);
        when(jdbc.queryForObject(anyString(), eq(Long.class))).thenReturn(1L);
        SmsDispatchService dispatch = mock(SmsDispatchService.class);
        doThrow(new RuntimeException("sms down")).when(dispatch).dispatch(any(), any(), any(), any(), any());
        NotificationService service = new NotificationService(jdbc, dispatch);

        assertThatCode(() -> service.send(1L, NotificationType.ORDER, "标题", "内容", 1L))
                .doesNotThrowAnyException();
        verify(dispatch).dispatch(1L, 1L, "ORDER", "标题", "内容");
    }

    @Test
    @DisplayName("接收人为空直接跳过；空类型兜底 SYSTEM")
    void nullUserSkippedAndNullTypeFallback() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.update(anyString(), any(Object[].class))).thenReturn(1);
        when(jdbc.queryForObject(anyString(), eq(Long.class))).thenReturn(3L);
        SmsDispatchService dispatch = mock(SmsDispatchService.class);
        NotificationService service = new NotificationService(jdbc, dispatch);

        service.send(null, NotificationType.BILL, "标题", "内容", 1L);
        verify(jdbc, never()).update(anyString(), any(Object[].class));

        service.send(2L, null, "标题", "内容", 1L);
        verify(dispatch).dispatch(3L, 2L, "SYSTEM", "标题", "内容");
    }

    @Test
    @DisplayName("标题/内容超长截断（100/500）")
    void truncatesTitleAndContent() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.update(anyString(), any(Object[].class))).thenReturn(1);
        when(jdbc.queryForObject(anyString(), eq(Long.class))).thenReturn(1L);
        SmsDispatchService dispatch = mock(SmsDispatchService.class);
        NotificationService service = new NotificationService(jdbc, dispatch);

        String title = "天".repeat(120);
        String content = "内".repeat(600);
        service.send(1L, NotificationType.SYSTEM, title, content, null);

        ArgumentCaptor<String> t = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> c = ArgumentCaptor.forClass(String.class);
        verify(dispatch).dispatch(eq(1L), eq(1L), eq("SYSTEM"), t.capture(), c.capture());
        assertThat(t.getValue()).hasSize(100);
        assertThat(c.getValue()).hasSize(500);
    }

    @Test
    @DisplayName("sendBatch：去重、逐用户独立写入，单个失败不影响其他用户；返回成功人数")
    void sendBatchDedupesAndContinues() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.update(anyString(), any(Object[].class)))
                .thenThrow(new RuntimeException("one user fail"))
                .thenReturn(1);
        when(jdbc.queryForObject(anyString(), eq(Long.class))).thenReturn(5L);
        SmsDispatchService dispatch = mock(SmsDispatchService.class);
        NotificationService service = new NotificationService(jdbc, dispatch);

        int ok = service.sendBatch(List.of(1L, 2L, 2L, 3L), NotificationType.SYSTEM, "标题", "内容", 1L);

        assertThat(ok).isEqualTo(2);
        verify(jdbc, times(3)).update(contains("insert into notification"), any(Object[].class));
        verify(dispatch, times(2)).dispatch(eq(5L), any(), eq("SYSTEM"), eq("标题"), eq("内容"));
        assertThat(service.sendBatch(null, NotificationType.SYSTEM, "标题", "内容", 1L)).isZero();
        assertThat(service.sendBatch(List.of(), NotificationType.SYSTEM, "标题", "内容", 1L)).isZero();
    }

    @Test
    @DisplayName("兼容入口 notify/notifyAll：字符串类型转枚举，非法类型兜底 SYSTEM")
    @SuppressWarnings("deprecation")
    void deprecatedStringEntryStillWorks() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.update(anyString(), any(Object[].class))).thenReturn(1);
        when(jdbc.queryForObject(anyString(), eq(Long.class))).thenReturn(1L);
        SmsDispatchService dispatch = mock(SmsDispatchService.class);
        NotificationService service = new NotificationService(jdbc, dispatch);

        service.notify(1L, "ORDER", "标题", "内容", 1L);
        service.notify(1L, "BAD_TYPE", "标题", "内容", 1L);
        service.notifyAll(List.of(2L, 3L), "BILL", "标题", "内容", null);

        verify(dispatch).dispatch(1L, 1L, "ORDER", "标题", "内容");
        verify(dispatch).dispatch(1L, 1L, "SYSTEM", "标题", "内容");
        verify(dispatch).dispatch(1L, 2L, "BILL", "标题", "内容");
        verify(dispatch).dispatch(1L, 3L, "BILL", "标题", "内容");
    }

    @Test
    @DisplayName("通知类型枚举：与数据库 CHECK/模板 code 一致，宽松解析")
    void notificationTypeEnum() {
        assertThat(NotificationType.values()).hasSize(4);
        assertThat(NotificationType.fromCode(" order ")).isEqualTo(NotificationType.ORDER);
        assertThat(NotificationType.fromCode("BAD")).isNull();
        assertThat(NotificationType.fromCode(null)).isNull();
        assertThat(NotificationType.isValid("system")).isTrue();
        assertThat(NotificationType.BILL.code()).isEqualTo("BILL");
        assertThat(NotificationType.BILL.label()).isEqualTo("账单通知");
    }
}

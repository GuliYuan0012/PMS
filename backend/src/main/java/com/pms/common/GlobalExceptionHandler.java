package com.pms.common;

import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * 全局异常处理：把各类异常统一翻译成 {@link ApiResponse}。
 *
 * <p>原则：只返回业务码与可展示文案，**不向前端暴露堆栈、SQL、类名**；
 * 完整堆栈只写服务端日志。
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /** 业务异常：由 Service 主动抛出，错误码与文案都按业务语义返回。 */
    @ExceptionHandler(BizException.class)
    public ResponseEntity<ApiResponse<Void>> handleBiz(BizException ex) {
        log.warn("业务异常: code={}, message={}", ex.getCode(), ex.getMessage());
        return ResponseEntity.status(ex.getHttpStatus())
                .body(ApiResponse.fail(ex.getCode(), ex.getMessage()));
    }

    /** {@code @Valid} 请求体校验失败：只回传第一个字段错误，避免暴露内部结构。 */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiResponse<Void>> handleInvalidBody(MethodArgumentNotValidException ex) {
        FieldError first = ex.getBindingResult().getFieldError();
        String detail = first == null
                ? ErrorCode.PARAM_INVALID.message()
                : first.getField() + " " + first.getDefaultMessage();
        log.warn("参数校验失败: {}", detail);
        return build(ErrorCode.PARAM_INVALID, detail);
    }

    /** 单个参数（@RequestParam / @PathVariable）校验失败。 */
    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ApiResponse<Void>> handleConstraint(ConstraintViolationException ex) {
        log.warn("参数校验失败: {}", ex.getMessage());
        return build(ErrorCode.PARAM_INVALID, ErrorCode.PARAM_INVALID.message());
    }

    /** 请求体无法解析（JSON 语法错误、类型不匹配）。 */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiResponse<Void>> handleUnreadable(HttpMessageNotReadableException ex) {
        log.warn("请求体解析失败: {}", ex.getMessage());
        return build(ErrorCode.BODY_UNREADABLE, ErrorCode.BODY_UNREADABLE.message());
    }

    /** 上传文件超过容器限制（Spring 默认 1MB，已在 application.yml 调到 2MB）。 */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ApiResponse<Void>> handleUploadTooLarge(MaxUploadSizeExceededException ex) {
        log.warn("上传文件超限: {}", ex.getMessage());
        return build(ErrorCode.BUSINESS_RULE, "图片不能超过 2MB");
    }

    /** 访问不存在的路径。 */
    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ApiResponse<Void>> handleNotFound(NoResourceFoundException ex) {
        return build(ErrorCode.NOT_FOUND, ErrorCode.NOT_FOUND.message());
    }

    /** 已登录但权限不足。 */
    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ApiResponse<Void>> handleAccessDenied(AccessDeniedException ex) {
        log.warn("越权访问: {}", ex.getMessage());
        return build(ErrorCode.FORBIDDEN, ErrorCode.FORBIDDEN.message());
    }

    /** 兜底：记录完整堆栈，对外只给通用提示。 */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Void>> handleUnexpected(Exception ex) {
        log.error("未预期异常", ex);
        return build(ErrorCode.INTERNAL_ERROR, ErrorCode.INTERNAL_ERROR.message());
    }

    private ResponseEntity<ApiResponse<Void>> build(ErrorCode code, String message) {
        return ResponseEntity.status(HttpStatus.valueOf(code.httpStatus()))
                .body(ApiResponse.fail(code.code(), message));
    }
}

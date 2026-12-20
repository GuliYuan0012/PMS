package com.pms.audit;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 统一审计注解：标记写操作，由 {@link AuditAspect} 自动记录操作人、脱敏参数、结果、耗时。
 * 审计写入失败只记日志，不影响主流程。
 */
@Documented
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface Audit {

    /** 模块，如 order/lease/visitor/config */
    String module();

    /** 动作（写入 audit_logs.action），如 ORDER_CREATE、KEY_BORROW */
    String action();

    /**
     * 目标前缀（写入 audit_logs.target）。为空时 target=module。
     * 非空时自动追加业务ID：优先返回值中的 id，其次第一个数字参数；idParam 可指定参数下标。
     */
    String target() default "";

    /**
     * 指定作为业务ID的参数下标（从 0 开始）。
     * -1 = 自动（返回值 id / 第一个数字参数）；-2 = 不追加 ID（target 即字面量）。
     */
    int idParam() default -1;
}

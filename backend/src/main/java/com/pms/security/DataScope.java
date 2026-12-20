package com.pms.security;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 统一数据范围（小区隔离）标记：标注在 Controller 类/方法上，
 * 由 {@link DataScopeInterceptor} 在请求进入时解析并写入 {@link DataScopeContext}；
 * 所有查询统一通过 {@link DataScopeService} 的 {@code appendProjectScope / resolveProjectFilter / currentProjectScope} 取范围。
 */
@Documented
@Target({ElementType.TYPE, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
public @interface DataScope {

    /** 请求中代表小区的参数名（默认 projectId）。 */
    String projectParam() default "projectId";
}

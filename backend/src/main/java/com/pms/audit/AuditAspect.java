package com.pms.audit;

import com.pms.security.UserPrincipal;
import com.pms.service.AuditLogService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.lang.reflect.Method;
import java.util.Map;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/**
 * @Audit 切面：记录操作人、脱敏参数、结果、耗时与成功/失败。
 *
 * <p>排序在事务拦截器之外（最高优先级）：业务事务提交/回滚后写审计，失败尝试也能落库；
 * 审计自身的任何异常都被吞掉，只打 warn，不阻断主流程。
 */
@Aspect
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class AuditAspect {

    private static final Logger log = LoggerFactory.getLogger(AuditAspect.class);

    private final AuditLogService auditLogService;

    public AuditAspect(AuditLogService auditLogService) {
        this.auditLogService = auditLogService;
    }

    @Around("@annotation(com.pms.audit.Audit)")
    public Object around(ProceedingJoinPoint pjp) throws Throwable {
        long start = System.currentTimeMillis();
        Method method = ((MethodSignature) pjp.getSignature()).getMethod();
        Audit audit = method.getAnnotation(Audit.class);
        if (audit == null) {
            return pjp.proceed();
        }
        Object[] args = pjp.getArgs();
        String params = buildParams(method, args);
        Object result;
        try {
            result = pjp.proceed();
        } catch (Throwable ex) {
            writeAudit(audit, method, args, params, null, ex, System.currentTimeMillis() - start);
            throw ex;
        }
        writeAudit(audit, method, args, params, result, null, System.currentTimeMillis() - start);
        return result;
    }

    /** 审计写入永不抛出。 */
    private void writeAudit(Audit audit, Method method, Object[] args, String params, Object result,
                            Throwable error, long durationMs) {
        try {
            long actorId = currentActorId();
            String target = resolveTarget(audit, args, result);
            String resultText;
            boolean success;
            if (error != null) {
                success = false;
                String m = error.getMessage();
                resultText = (m == null || m.isBlank()) ? error.getClass().getSimpleName() : m;
            } else {
                success = true;
                resultText = resultSummary(result);
            }
            String note = "params: " + params + "; result: " + AuditMasker.truncate(AuditMasker.mask(resultText))
                    + "; durationMs: " + durationMs + "; success: " + success
                    + (error != null ? "; error: " + error.getClass().getSimpleName() : "");
            auditLogService.record(actorId, audit.action(), target, AuditMasker.limit(note));
        } catch (Exception ex) {
            log.warn("写审计日志失败（不影响主流程）: action={}, err={}", audit.action(), ex.getMessage());
        }
    }

    private long currentActorId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof UserPrincipal p && p.userId() != null) {
            return p.userId();
        }
        // 无登录上下文（定时任务等）按系统账号记录
        return 1L;
    }

    private String resolveTarget(Audit audit, Object[] args, Object result) {
        String prefix = audit.target();
        if (prefix == null || prefix.isEmpty()) {
            return audit.module();
        }
        if (audit.idParam() == -2) {
            return prefix;
        }
        Object id = null;
        if (audit.idParam() >= 0 && audit.idParam() < args.length) {
            id = args[audit.idParam()];
        } else {
            id = resultId(result);
            if (id == null) {
                for (Object a : args) {
                    if (a instanceof Number) {
                        id = a;
                        break;
                    }
                }
            }
        }
        if (id == null) {
            return prefix;
        }
        String idText = AuditMasker.mask(String.valueOf(id));
        return prefix + ":" + idText;
    }

    private Object resultId(Object result) {
        if (result == null) {
            return null;
        }
        if (result instanceof Map<?, ?> map) {
            Object id = map.get("id");
            if (id == null) {
                id = map.get("ID");
            }
            return id;
        }
        if (result.getClass().isRecord()) {
            for (var rc : result.getClass().getRecordComponents()) {
                if ("id".equals(rc.getName())) {
                    try {
                        Method accessor = rc.getAccessor();
                        accessor.setAccessible(true);
                        return accessor.invoke(result);
                    } catch (Exception ignored) {
                        return null;
                    }
                }
            }
        }
        try {
            Method getId = result.getClass().getMethod("getId");
            return getId.invoke(result);
        } catch (Exception ignored) {
            return null;
        }
    }

    private String resultSummary(Object result) {
        if (result == null) {
            return "void";
        }
        if (result instanceof byte[] b) {
            return "bytes(" + b.length + ")";
        }
        return AuditMasker.describe(result);
    }

    private String buildParams(Method method, Object[] args) {
        String[] names = parameterNames(method);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < args.length; i++) {
            Object a = args[i];
            if (a instanceof HttpServletRequest || a instanceof HttpServletResponse
                    || a instanceof HttpSession || a instanceof Authentication
                    || a instanceof java.security.Principal) {
                continue;
            }
            String name = i < names.length ? names[i] : ("arg" + i);
            String value;
            try {
                value = AuditMasker.describe(name, a);
            } catch (Exception ex) {
                value = "***";
            }
            if (value == null) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append(", ");
            }
            sb.append(name).append('=').append(value);
        }
        return AuditMasker.limit(sb.toString());
    }

    private String[] parameterNames(Method method) {
        var params = method.getParameters();
        String[] names = new String[params.length];
        for (int i = 0; i < params.length; i++) {
            names[i] = params[i].isNamePresent() ? params[i].getName() : ("arg" + i);
        }
        return names;
    }
}

package com.pms.security;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.pms.repository.SysUserRepository;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * 账号状态缓存：key 为 userId，TTL 5 分钟。
 *
 * <p>JWT 过滤器每个请求都需要知道账号是否仍为 ACTIVE，直接查库代价高，
 * 因此缓存布尔结果（true=可访问，false=已禁用/锁定）。禁用、启用等写操作由
 * {@code AdminUserService} 主动调用 {@link #evict(Long)} 失效缓存。
 *
 * <p>库中查不到该用户（例如已删除账号或测试中的合成令牌）时按“可访问”处理，
 * 保持与改造前一致的行为；这是有意的取舍：JWT 已由签名保证、账号删除属于极少数场景。
 */
@Component
public class UserStatusCache {

    private static final Logger log = LoggerFactory.getLogger(UserStatusCache.class);

    /** 缓存 TTL：5 分钟。 */
    public static final Duration TTL = Duration.ofMinutes(5);

    private final Cache<Long, Boolean> cache;
    private final SysUserRepository userRepository;

    public UserStatusCache(SysUserRepository userRepository) {
        this.userRepository = userRepository;
        this.cache = Caffeine.newBuilder()
                .maximumSize(10_000)
                .expireAfterWrite(TTL)
                .build();
    }

    /** 账号是否可访问（ACTIVE）。 */
    public boolean isActive(Long userId) {
        if (userId == null) {
            return false;
        }
        Boolean active = cache.get(userId, id -> userRepository.findById(id)
                .map(u -> "ACTIVE".equals(u.getStatus()))
                .orElse(Boolean.TRUE));
        return Boolean.TRUE.equals(active);
    }

    /** 禁用/启用/改状态后主动失效该用户缓存。 */
    public void evict(Long userId) {
        if (userId != null) {
            cache.invalidate(userId);
            log.debug("已清除账号状态缓存: userId={}", userId);
        }
    }

    public void evictAll() {
        cache.invalidateAll();
    }

    /** 仅供测试/监控：当前缓存条目数。 */
    public long size() {
        return cache.estimatedSize();
    }
}
package com.pms.job;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * 分布式锁：直接复用现有 MySQL 依赖的会话级命名锁 {@code GET_LOCK / RELEASE_LOCK}，
 * 不引入新依赖、不建锁表；连接断开自动释放，多实例互斥。
 */
@Component
public class JobLockManager {

    private static final Logger log = LoggerFactory.getLogger(JobLockManager.class);
    private static final int MAX_LOCK_NAME = 64;

    private final JdbcTemplate jdbc;

    public JobLockManager(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record LockResult<T>(boolean acquired, T result) {
    }

    /** 尝试非阻塞获取锁（timeout=0）；获取失败返回 acquired=false 且不执行 action。 */
    public <T> LockResult<T> execute(String lockName, Supplier<T> action) {
        String name = lockName.length() > MAX_LOCK_NAME ? lockName.substring(0, MAX_LOCK_NAME) : lockName;
        return jdbc.execute((ConnectionCallback<LockResult<T>>) conn -> {
            int got = 0;
            try (PreparedStatement ps = conn.prepareStatement("select get_lock(?, 0)")) {
                ps.setString(1, name);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        got = rs.getInt(1);
                    }
                }
            }
            if (got != 1) {
                return new LockResult<>(false, null);
            }
            try {
                return new LockResult<>(true, action.get());
            } finally {
                try (PreparedStatement ps = conn.prepareStatement("select release_lock(?)")) {
                    ps.setString(1, name);
                    try (ResultSet rs = ps.executeQuery()) {
                        rs.next();
                    }
                } catch (Exception ex) {
                    log.warn("释放定时任务锁失败（连接关闭后会自动释放）: lock={}, err={}", name, ex.getMessage());
                }
            }
        });
    }
}

package com.pms.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/** 管理操作审计：写入 audit_logs，失败不影响主流程（只记日志）。 */
@Service
public class AuditLogService {

    private final JdbcTemplate jdbc;

    public AuditLogService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void record(Long actorId, String action, String target, String detail) {
        jdbc.update("INSERT INTO audit_logs (actor_id, action, target, detail_json) VALUES (?, ?, ?, ?)",
                actorId, action, target, detail == null ? null : "{\"note\":\"" + detail.replace("\"", "'") + "\"}");
    }
}
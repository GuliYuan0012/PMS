-- ============================================================
-- V15__notice_read.sql  公告阅读记录 + 公告管理权限补齐
-- ============================================================

CREATE TABLE notice_read (
    id        BIGINT   NOT NULL AUTO_INCREMENT COMMENT '主键',
    notice_id BIGINT   NOT NULL COMMENT '公告 notice.id',
    user_id   BIGINT   NOT NULL COMMENT '读者 sys_user.id',
    read_at   DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '首次阅读时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_notice_read (notice_id, user_id),
    KEY idx_notice_read_user (user_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '公告阅读记录';

-- 超管也能发布/查看公告
INSERT IGNORE INTO role_permissions (role, permission_code) VALUES
    ('ADMIN', 'notice:read'),
    ('ADMIN', 'notice:publish');
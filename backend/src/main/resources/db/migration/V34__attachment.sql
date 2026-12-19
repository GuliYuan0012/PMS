-- ============================================================
-- V34__attachment.sql  统一附件表（对齐旧 attachment 字段 + 软删） + 权限 + 清理配置
-- ============================================================

CREATE TABLE attachment (
    id           BIGINT       NOT NULL AUTO_INCREMENT COMMENT '文件ID',
    biz_type     VARCHAR(20)  NOT NULL COMMENT '业务类型 REPAIR_ORDER/NOTICE/INSPECTION/RENOVATION/LEASE/INCIDENT/ACCEPTANCE/OTHER',
    biz_id       BIGINT       NOT NULL COMMENT '业务ID',
    file_name    VARCHAR(200) NOT NULL COMMENT '原始文件名',
    file_path    VARCHAR(500) NOT NULL COMMENT '存储路径（/uploads/ 下的随机路径，不可预测）',
    content_type VARCHAR(100) DEFAULT NULL COMMENT 'MIME 类型',
    size_bytes   BIGINT       DEFAULT NULL COMMENT '文件大小（字节）',
    uploader_id  BIGINT       NOT NULL COMMENT '上传人 sys_user.id',
    is_deleted   TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '软删标志：0 正常 / 1 已删除',
    deleted_at   DATETIME     DEFAULT NULL COMMENT '删除时间',
    deleted_by   BIGINT       DEFAULT NULL COMMENT '删除人',
    created_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_attachment_biz (biz_type, biz_id, is_deleted),
    KEY idx_attachment_uploader (uploader_id),
    KEY idx_attachment_deleted (is_deleted, deleted_at),
    CONSTRAINT ck_attachment_biz_type CHECK (biz_type IN
        ('REPAIR_ORDER', 'NOTICE', 'INSPECTION', 'RENOVATION', 'LEASE', 'INCIDENT', 'ACCEPTANCE', 'OTHER'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '统一附件表';

INSERT IGNORE INTO permissions (code, module, action, description) VALUES
    ('attachment:read',   'attachment', 'read',   '查看业务附件'),
    ('attachment:upload', 'attachment', 'upload', '上传业务附件'),
    ('attachment:manage', 'attachment', 'manage', '管理/删除附件、清理孤儿文件');

INSERT IGNORE INTO role_permissions (role, permission_code) VALUES
    ('RESIDENT', 'attachment:read'), ('RESIDENT', 'attachment:upload'),
    ('STAFF', 'attachment:read'), ('STAFF', 'attachment:upload'), ('STAFF', 'attachment:manage'),
    ('ADMIN', 'attachment:read'), ('ADMIN', 'attachment:upload'), ('ADMIN', 'attachment:manage');

-- 孤儿文件清理配置（小时 / 软删记录保留天数）
INSERT IGNORE INTO sys_config (config_key, config_value, description, encrypted) VALUES
    ('attachment.orphan-hours', '24', '无引用物理文件保留多少小时后清理（孤儿文件）', 0),
    ('attachment.purge-days',   '7',  '软删附件记录保留多少天后彻底清理（含物理文件）', 0);

-- ============================================================
-- V13__project.sql  小区（项目）管理
-- ============================================================

CREATE TABLE project (
    id               BIGINT       NOT NULL AUTO_INCREMENT COMMENT '小区ID',
    name             VARCHAR(50)  NOT NULL COMMENT '小区名称',
    address          VARCHAR(200) NOT NULL COMMENT '地址',
    area             DECIMAL(10,2) NOT NULL COMMENT '占地面积（㎡）',
    building_count   INT          NOT NULL DEFAULT 0 COMMENT '楼栋数',
    property_company VARCHAR(100) NULL COMMENT '物业公司',
    contact_name     VARCHAR(50)  NULL COMMENT '联系人',
    contact_phone    VARCHAR(20)  NULL COMMENT '联系电话',
    status           VARCHAR(20)  NOT NULL DEFAULT 'ENABLED' COMMENT 'ENABLED 启用 / DISABLED 停用',
    deleted          TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '软删除标记',
    created_at       DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at       DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    -- 未删除的小区名称全局唯一（软删除后可复用同名）
    active_name      VARCHAR(50)  GENERATED ALWAYS AS (IF(deleted = 0, name, NULL)) STORED,
    UNIQUE KEY uk_project_active_name (active_name),
    KEY idx_project_status (status),
    CONSTRAINT ck_project_status CHECK (status IN ('ENABLED', 'DISABLED')),
    CONSTRAINT ck_project_area CHECK (area > 0)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '小区（项目）';

-- 房屋归属小区：用于「删除小区前校验是否有关联楼栋」
ALTER TABLE house ADD COLUMN project_id BIGINT NULL COMMENT '所属小区 project.id' AFTER id;
ALTER TABLE house ADD KEY idx_house_project (project_id);

-- 默认小区，承接已有房屋
INSERT INTO project (id, name, address, area, building_count, property_company, contact_name, contact_phone, status)
VALUES (1, '示例小区', '待补充', 10000.00, 2, '示例物业公司', '管理员', '13800000000', 'ENABLED');
UPDATE house SET project_id = 1 WHERE project_id IS NULL;

-- 权限：查看 / 管理小区
INSERT IGNORE INTO permissions (code, module, action, description) VALUES
    ('project:read', 'project', 'read', '查看小区'),
    ('project:manage', 'project', 'manage', '管理小区');

INSERT IGNORE INTO role_permissions (role, permission_code) VALUES
    ('ADMIN', 'project:read'),
    ('ADMIN', 'project:manage');
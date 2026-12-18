-- ============================================================
-- V21__device.sql  设备管理 + 巡检单（用于删除前校验）
-- ============================================================

CREATE TABLE device (
    id             BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键，即设备ID',
    name           VARCHAR(100) NOT NULL COMMENT '设备名称',
    device_type    VARCHAR(20)  NOT NULL COMMENT '类型：ELEVATOR 电梯 / FIRE 消防 / PUMP 水泵 / ACCESS 门禁 / SURVEILLANCE 监控',
    project_id     BIGINT       NOT NULL COMMENT '所属小区 project.id',
    building_id    BIGINT       DEFAULT NULL COMMENT '所属楼栋 building.id（可空）',
    location       VARCHAR(200) DEFAULT NULL COMMENT '位置描述',
    brand_model    VARCHAR(100) DEFAULT NULL COMMENT '品牌型号',
    install_date   DATE         DEFAULT NULL COMMENT '安装日期',
    warranty_until DATE         DEFAULT NULL COMMENT '保修到期日',
    status         VARCHAR(20)  NOT NULL DEFAULT 'NORMAL' COMMENT 'NORMAL 正常 / REPAIRING 维修中 / DISABLED 停用 / SCRAPPED 报废',
    owner_name     VARCHAR(50)  DEFAULT NULL COMMENT '责任人',
    created_at     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_device_project (project_id),
    KEY idx_device_type (device_type),
    KEY idx_device_status (status),
    KEY idx_device_warranty (warranty_until),
    CONSTRAINT ck_device_type CHECK (device_type IN ('ELEVATOR', 'FIRE', 'PUMP', 'ACCESS', 'SURVEILLANCE')),
    CONSTRAINT ck_device_status CHECK (status IN ('NORMAL', 'REPAIRING', 'DISABLED', 'SCRAPPED'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '设备台账';

CREATE TABLE inspection_order (
    id           BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    device_id    BIGINT       NOT NULL COMMENT 'device.id',
    inspector_id BIGINT       DEFAULT NULL COMMENT '巡检人 sys_user.id',
    status       VARCHAR(20)  NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING 待巡检 / IN_PROGRESS 巡检中 / COMPLETED 已完成 / CANCELED 已取消',
    planned_at   DATETIME     DEFAULT NULL COMMENT '计划巡检时间',
    completed_at DATETIME     DEFAULT NULL COMMENT '完成时间',
    remark       VARCHAR(500) DEFAULT NULL COMMENT '备注',
    created_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_inspection_device (device_id, status),
    CONSTRAINT ck_inspection_status CHECK (status IN ('PENDING', 'IN_PROGRESS', 'COMPLETED', 'CANCELED'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '设备巡检单';

-- 设备管理权限：员工管理本小区设备，超管全部
INSERT IGNORE INTO permissions (code, module, action, description) VALUES
    ('device:read',   'device', 'read',   '查看设备'),
    ('device:manage', 'device', 'manage', '维护设备');

INSERT IGNORE INTO role_permissions (role, permission_code) VALUES
    ('STAFF', 'device:read'),
    ('STAFF', 'device:manage'),
    ('ADMIN', 'device:read'),
    ('ADMIN', 'device:manage');
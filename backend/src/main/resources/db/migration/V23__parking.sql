-- ============================================================
-- V23__parking.sql  车位 / 车辆 / 临停计费规则 / 出入记录
-- ============================================================

CREATE TABLE parking_space (
    id         BIGINT      NOT NULL AUTO_INCREMENT COMMENT '车位ID',
    code       VARCHAR(30) NOT NULL COMMENT '车位编号（小区内唯一）',
    project_id BIGINT      NOT NULL COMMENT '所属小区 project.id',
    space_type VARCHAR(20) NOT NULL DEFAULT 'RENT' COMMENT 'OWNERSHIP 产权 / RENT 租赁 / TEMP 临停',
    house_id   BIGINT      DEFAULT NULL COMMENT '绑定房屋 house.id',
    status     VARCHAR(20) NOT NULL DEFAULT 'FREE' COMMENT 'FREE 空闲 / RENTED 已租 / SOLD 已售 / OCCUPIED 占用',
    created_at DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_space_project_code (project_id, code),
    KEY idx_space_project (project_id),
    KEY idx_space_status (status),
    CONSTRAINT ck_space_type CHECK (space_type IN ('OWNERSHIP', 'RENT', 'TEMP')),
    CONSTRAINT ck_space_status CHECK (status IN ('FREE', 'RENTED', 'SOLD', 'OCCUPIED'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '车位';

CREATE TABLE vehicle (
    id           BIGINT       NOT NULL AUTO_INCREMENT COMMENT '车辆ID',
    plate_no     VARCHAR(20)  NOT NULL COMMENT '车牌号（全库唯一）',
    vehicle_type VARCHAR(20)  NOT NULL DEFAULT 'TEMP' COMMENT 'OWNER 业主车 / MONTHLY 月租 / TEMP 临停',
    project_id   BIGINT       NOT NULL COMMENT '所属小区 project.id',
    space_id     BIGINT       DEFAULT NULL COMMENT '绑定车位 parking_space.id',
    house_id     BIGINT       DEFAULT NULL COMMENT '绑定房屋 house.id',
    owner_name   VARCHAR(50)  DEFAULT NULL COMMENT '车主/联系人',
    owner_phone  VARCHAR(20)  DEFAULT NULL COMMENT '联系电话',
    valid_until  DATE         DEFAULT NULL COMMENT '月租有效期（MONTHLY 使用）',
    status       VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE 正常 / DISABLED 停用',
    created_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_vehicle_plate (plate_no),
    KEY idx_vehicle_project (project_id),
    KEY idx_vehicle_type (vehicle_type),
    KEY idx_vehicle_space (space_id),
    CONSTRAINT ck_vehicle_type CHECK (vehicle_type IN ('OWNER', 'MONTHLY', 'TEMP')),
    CONSTRAINT ck_vehicle_status CHECK (status IN ('ACTIVE', 'DISABLED')),
    CONSTRAINT ck_vehicle_target CHECK (space_id IS NOT NULL OR house_id IS NOT NULL)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '车辆';

CREATE TABLE parking_fee_rule (
    id                   BIGINT   NOT NULL AUTO_INCREMENT COMMENT '主键',
    project_id           BIGINT   NOT NULL COMMENT '所属小区',
    free_minutes         INT      NOT NULL DEFAULT 30 COMMENT '免费时长（分钟）',
    hourly_fee_fen       BIGINT   NOT NULL DEFAULT 500 COMMENT '每小时费率（分）',
    daily_cap_fen        BIGINT   NOT NULL DEFAULT 5000 COMMENT '每日封顶（分，0 表示不封顶）',
    monthly_fee_item_id  BIGINT   NOT NULL DEFAULT 6 COMMENT '月租对应的 fee_item.id（默认 6=停车费）',
    updated_by           BIGINT   DEFAULT NULL,
    created_at           DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at           DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_rule_project (project_id),
    CONSTRAINT ck_rule_fee CHECK (free_minutes >= 0 AND hourly_fee_fen >= 0 AND daily_cap_fen >= 0)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '临停/月租计费规则（每小区一条）';

CREATE TABLE parking_entry_log (
    id           BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
    project_id   BIGINT      NOT NULL COMMENT '所属小区',
    vehicle_id   BIGINT      DEFAULT NULL COMMENT 'vehicle.id',
    plate_no     VARCHAR(20) NOT NULL COMMENT '车牌号',
    vehicle_type VARCHAR(20) NOT NULL COMMENT '入场时的车辆类型快照',
    space_id     BIGINT      DEFAULT NULL COMMENT '停放车位',
    entry_at     DATETIME    NOT NULL COMMENT '入场时间',
    exit_at      DATETIME    DEFAULT NULL COMMENT '出场时间',
    fee_fen      BIGINT      NOT NULL DEFAULT 0 COMMENT '停车费（分）',
    status       VARCHAR(20) NOT NULL DEFAULT 'IN_PARKING' COMMENT 'IN_PARKING 在场 / EXITED 已出场',
    created_at   DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at   DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_entry_plate (plate_no),
    KEY idx_entry_project_status (project_id, status),
    KEY idx_entry_vehicle (vehicle_id),
    CONSTRAINT ck_entry_status CHECK (status IN ('IN_PARKING', 'EXITED'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '车辆出入记录';

INSERT IGNORE INTO permissions (code, module, action, description) VALUES
    ('parking:read',   'parking', 'read',   '查看车位/车辆/出入记录'),
    ('parking:manage', 'parking', 'manage', '维护车位车辆、续费与出入场');

INSERT IGNORE INTO role_permissions (role, permission_code) VALUES
    ('STAFF', 'parking:read'), ('STAFF', 'parking:manage'),
    ('ADMIN', 'parking:read'), ('ADMIN', 'parking:manage');
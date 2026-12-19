-- ============================================================
-- V22__inspection.sql  巡检计划 + 巡检记录；巡检任务复用 inspection_order
-- ============================================================

-- 巡检任务（inspection_order）扩展：来源计划 + 周期键（唯一防重）+ 区域
ALTER TABLE inspection_order MODIFY COLUMN device_id BIGINT NULL COMMENT 'device.id（区域巡检时为空）';
ALTER TABLE inspection_order ADD COLUMN plan_id BIGINT NULL COMMENT 'inspection_plan.id（计划生成的任务）';
ALTER TABLE inspection_order ADD COLUMN period_key VARCHAR(20) NULL COMMENT '周期键：DAILY yyyy-MM-dd / WEEKLY yyyy-Www / MONTHLY yyyy-MM / YEARLY yyyy';
ALTER TABLE inspection_order ADD COLUMN area VARCHAR(200) NULL COMMENT '巡检区域（区域巡检时使用）';
ALTER TABLE inspection_order ADD KEY idx_inspection_plan (plan_id);
-- 同一计划同一周期只允许一张任务（并发/重复触发由唯一索引兜底）
ALTER TABLE inspection_order ADD UNIQUE KEY uk_inspection_plan_period (plan_id, period_key);

CREATE TABLE inspection_plan (
    id              BIGINT       NOT NULL AUTO_INCREMENT COMMENT '计划ID',
    name            VARCHAR(100) NOT NULL COMMENT '计划名称',
    project_id      BIGINT       NOT NULL COMMENT '所属小区 project.id',
    device_id       BIGINT       DEFAULT NULL COMMENT '设备ID（与 area 二选一）',
    area            VARCHAR(200) DEFAULT NULL COMMENT '巡检区域（与 device_id 二选一）',
    inspection_type VARCHAR(10)  NOT NULL COMMENT 'DAILY 日检 / WEEKLY 周检 / MONTHLY 月检 / YEARLY 年检',
    owner_name      VARCHAR(50)  DEFAULT NULL COMMENT '负责人',
    cron_expr       VARCHAR(64)  DEFAULT NULL COMMENT 'cron 表达式；为空时按 inspection_type 取默认周期',
    status          VARCHAR(10)  NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE 启用 / PAUSED 暂停',
    created_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_plan_project (project_id),
    KEY idx_plan_status (status),
    CONSTRAINT ck_plan_type CHECK (inspection_type IN ('DAILY', 'WEEKLY', 'MONTHLY', 'YEARLY')),
    CONSTRAINT ck_plan_status CHECK (status IN ('ACTIVE', 'PAUSED')),
    CONSTRAINT ck_plan_target CHECK (device_id IS NOT NULL OR area IS NOT NULL)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '巡检计划';

CREATE TABLE inspection_record (
    id              BIGINT       NOT NULL AUTO_INCREMENT COMMENT '记录ID',
    plan_id         BIGINT       NOT NULL COMMENT 'inspection_plan.id',
    task_id         BIGINT       DEFAULT NULL COMMENT 'inspection_order.id（由任务提交时非空）',
    inspector_id    BIGINT       NOT NULL COMMENT '巡检人 sys_user.id',
    inspected_at    DATETIME     NOT NULL COMMENT '巡检时间',
    result          VARCHAR(10)  NOT NULL COMMENT 'NORMAL 正常 / ABNORMAL 异常',
    abnormal_desc   VARCHAR(500) DEFAULT NULL COMMENT '异常描述（ABNORMAL 时必填）',
    image_urls      TEXT         DEFAULT NULL COMMENT '图片地址，逗号分隔（走 /api/uploads/image 上传校验）',
    repair_order_id BIGINT       DEFAULT NULL COMMENT '异常自动生成的 repair_order.id',
    created_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_record_plan (plan_id),
    KEY idx_record_task (task_id),
    KEY idx_record_inspector (inspector_id),
    CONSTRAINT ck_record_result CHECK (result IN ('NORMAL', 'ABNORMAL'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '巡检记录';

-- 设备巡检权限
INSERT IGNORE INTO permissions (code, module, action, description) VALUES
    ('inspection:read',   'inspection', 'read',   '查看巡检计划/任务/记录'),
    ('inspection:manage', 'inspection', 'manage', '维护巡检计划并提交巡检记录');

INSERT IGNORE INTO role_permissions (role, permission_code) VALUES
    ('STAFF', 'inspection:read'),
    ('STAFF', 'inspection:manage'),
    ('ADMIN', 'inspection:read'),
    ('ADMIN', 'inspection:manage');
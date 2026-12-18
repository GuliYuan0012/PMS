-- ============================================================
-- V14__property_structure.sql  房产层级：小区 → 楼栋 → 单元 → 房间
-- 说明：房间沿用 house 表（bill / resident / repair_order 均以 house_id 关联），
--      新增 unit_id、room_type、layout，并扩展状态枚举。
-- ============================================================

CREATE TABLE building (
    id          BIGINT      NOT NULL AUTO_INCREMENT COMMENT '楼栋ID',
    project_id  BIGINT      NOT NULL COMMENT '所属小区 project.id',
    name        VARCHAR(50) NOT NULL COMMENT '楼栋名称',
    floor_count INT         NOT NULL DEFAULT 0 COMMENT '楼层数',
    unit_count  INT         NOT NULL DEFAULT 0 COMMENT '单元数',
    created_at  DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at  DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_building_project_name (project_id, name),
    KEY idx_building_project (project_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '楼栋';

CREATE TABLE unit (
    id          BIGINT      NOT NULL AUTO_INCREMENT COMMENT '单元ID',
    building_id BIGINT      NOT NULL COMMENT '所属楼栋 building.id',
    name        VARCHAR(50) NOT NULL COMMENT '单元名称',
    created_at  DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at  DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_unit_building_name (building_id, name),
    KEY idx_unit_building (building_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '单元';

-- 房间表（沿用 house）
ALTER TABLE house
    ADD COLUMN unit_id   BIGINT      NULL COMMENT '所属单元 unit.id' AFTER project_id,
    ADD COLUMN room_type VARCHAR(20) NOT NULL DEFAULT 'RESIDENTIAL' COMMENT 'RESIDENTIAL 住宅 / SHOP 商铺 / PARKING 车位' AFTER area,
    ADD COLUMN layout    VARCHAR(50) NULL COMMENT '户型' AFTER room_type,
    ADD KEY idx_house_unit (unit_id);

-- 状态扩展为：空置 / 已入住 / 已售未入住（NORMAL 为历史数据兼容值）
ALTER TABLE house DROP CHECK ck_house_status;
ALTER TABLE house ADD CONSTRAINT ck_house_status
    CHECK (status IN ('NORMAL', 'VACANT', 'OCCUPIED', 'SOLD_UNOCCUPIED', 'DISABLED'));
ALTER TABLE house ADD CONSTRAINT ck_room_type
    CHECK (room_type IN ('RESIDENTIAL', 'SHOP', 'PARKING'));

-- 由现有房屋反推楼栋（同名楼栋合并，楼层按房号前缀推算）
INSERT INTO building (project_id, name, floor_count, unit_count)
SELECT COALESCE(h.project_id, 1),
       h.building_no,
       COALESCE(MAX(CASE WHEN CHAR_LENGTH(h.room_no) > 2
                         THEN CAST(LEFT(h.room_no, CHAR_LENGTH(h.room_no) - 2) AS UNSIGNED)
                         ELSE 1 END), 0),
       COUNT(DISTINCT h.unit_no)
  FROM house h
 GROUP BY COALESCE(h.project_id, 1), h.building_no;

-- 由现有房屋反推单元
INSERT INTO unit (building_id, name)
SELECT b.id, h.unit_no
  FROM (SELECT DISTINCT COALESCE(project_id, 1) AS project_id, building_no, unit_no FROM house) h
  JOIN building b ON b.project_id = h.project_id AND b.name = h.building_no;

-- 回填 house.unit_id
UPDATE house h
  JOIN building b ON b.project_id = COALESCE(h.project_id, 1) AND b.name = h.building_no
  JOIN unit u ON u.building_id = b.id AND u.name = h.unit_no
   SET h.unit_id = u.id;

-- 兼容：历史 NORMAL 状态统一视为「已入住」
UPDATE house SET status = 'OCCUPIED' WHERE status = 'NORMAL';
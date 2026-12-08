-- ============================================================
-- V2__permissions.sql  权限点与角色权限映射
-- 依据：docs/04-权限.md（42 个权限点、4 个基础角色、49 条映射）
-- 说明：V1 已执行，按 Flyway 规则只能新增，不得修改 V1
-- ============================================================

-- ------------------------------------------------------------
-- 14. permissions 权限点
-- ------------------------------------------------------------
CREATE TABLE permissions (
    id          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    code        VARCHAR(64)  NOT NULL COMMENT '权限点，格式 模块:动作',
    module      VARCHAR(32)  NOT NULL COMMENT '模块，如 order',
    action      VARCHAR(32)  NOT NULL COMMENT '动作，如 assign',
    description VARCHAR(200) NOT NULL COMMENT '一句话说明',
    created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_permission_code (code),
    KEY idx_permission_module (module)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '权限点';

-- ------------------------------------------------------------
-- 15. role_permissions 角色权限映射
--     role 只存 4 个基础角色；岗位细分（客服/收费/保安/维修/经理）
--     在代码层校验，见 docs/04-权限.md §三
-- ------------------------------------------------------------
CREATE TABLE role_permissions (
    id              BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
    role            VARCHAR(32) NOT NULL COMMENT 'GUEST/RESIDENT/STAFF/ADMIN',
    permission_code VARCHAR(64) NOT NULL COMMENT 'permissions.code（逻辑外键）',
    created_at      DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_role_permission (role, permission_code),
    KEY idx_rp_role (role),
    CONSTRAINT ck_rp_role CHECK (role IN ('GUEST', 'RESIDENT', 'STAFF', 'ADMIN'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '角色权限映射';

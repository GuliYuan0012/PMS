-- ============================================================
-- V38__permission_consolidate_datascope.sql
-- 1) 权限合并兼容映射（不删除任何权限点/角色引用，保留旧 code 兼容）
-- 2) 状态机流转 -> 权限点（flow_transition.required_permission）
-- 3) 数据范围：超管是否强制过滤 配置项
-- ============================================================

CREATE TABLE permission_alias (
    alias_code     VARCHAR(50)  NOT NULL COMMENT '旧/别名权限点（保留兼容）',
    canonical_code VARCHAR(50)  NOT NULL COMMENT '合并后的规范权限点',
    note           VARCHAR(200) DEFAULT NULL,
    created_at     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (alias_code),
    KEY idx_permission_alias_canonical (canonical_code)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '权限点合并兼容映射（旧 code -> 规范 code）';

-- 语义重复点合并（旧权限点与角色引用均保留；鉴权时双向展开）
INSERT IGNORE INTO permission_alias (alias_code, canonical_code, note) VALUES
    ('report:export',   'finance:export', '月度收缴报表导出合并到财务报表导出'),
    ('loginlog:read',   'system:audit',   '登录日志查看合并到审计日志查看'),
    ('loginlog:export', 'system:audit',   '登录日志导出合并到审计日志（导出动作仍写 EXPORT_LOGIN_LOGS）');

-- 状态机操作角色对接权限点：flow_transition 增加 required_permission
ALTER TABLE flow_transition
    ADD COLUMN required_permission VARCHAR(50) DEFAULT NULL
    COMMENT '执行该流转所需权限点（由 FlowEngine 对当前登录用户校验；SYSTEM/内部显式调用不受限）'
    AFTER allowed_roles;

UPDATE flow_transition SET required_permission = 'order:submit' WHERE module_code = 'REPAIR_ORDER' AND action IN ('SUBMIT', 'CANCEL', 'REOPEN');
UPDATE flow_transition SET required_permission = 'order:assign' WHERE module_code = 'REPAIR_ORDER' AND action = 'ASSIGN';
UPDATE flow_transition SET required_permission = 'order:merge' WHERE module_code = 'REPAIR_ORDER' AND action = 'MERGE';
UPDATE flow_transition SET required_permission = 'order:invalidate' WHERE module_code = 'REPAIR_ORDER' AND action = 'INVALIDATE' AND from_state <> 'ASSIGNED';
UPDATE flow_transition SET required_permission = 'order:assign' WHERE module_code = 'REPAIR_ORDER' AND action = 'INVALIDATE' AND from_state = 'ASSIGNED';
UPDATE flow_transition SET required_permission = 'order:work' WHERE module_code = 'REPAIR_ORDER' AND action IN ('ACCEPT', 'REJECT', 'START', 'SUSPEND', 'RESUME', 'NO_ACCESS', 'COMPLETE');
UPDATE flow_transition SET required_permission = 'order:accept' WHERE module_code = 'REPAIR_ORDER' AND action = 'ACCEPTANCE';
UPDATE flow_transition SET required_permission = 'order:work' WHERE module_code = 'REPAIR_ORDER' AND action = 'ACCEPTANCE_REJECT' AND from_state = 'IN_PROGRESS';
UPDATE flow_transition SET required_permission = 'order:accept' WHERE module_code = 'REPAIR_ORDER' AND action = 'ACCEPTANCE_REJECT' AND from_state = 'PENDING_ACCEPT';

UPDATE flow_transition SET required_permission = 'inspection:manage' WHERE module_code = 'INSPECTION_TASK';
UPDATE flow_transition SET required_permission = 'lease:manage' WHERE module_code = 'LEASE_CONTRACT';
UPDATE flow_transition SET required_permission = 'renovation:manage' WHERE module_code = 'RENOVATION';
UPDATE flow_transition SET required_permission = 'invoice:apply' WHERE module_code = 'INVOICE' AND action = 'CREATE';
UPDATE flow_transition SET required_permission = 'invoice:manage' WHERE module_code = 'INVOICE' AND action IN ('ISSUE', 'CANCEL');
UPDATE flow_transition SET required_permission = 'visitor:register' WHERE module_code = 'VISITOR' AND action IN ('REGISTER', 'CANCEL');
UPDATE flow_transition SET required_permission = 'visitor:verify' WHERE module_code = 'VISITOR' AND action IN ('APPROVE', 'REJECT', 'ENTER', 'EXPIRE');

-- 数据范围：超管是否按所属小区强制过滤（false = 超管看全部，保持既有语义；true = 与员工一样按 sys_user.project_id 隔离）
INSERT IGNORE INTO sys_config (config_key, config_value, description, encrypted) VALUES
    ('security.datascope.admin-filtered', 'false', '超管是否强制按所属小区过滤（false=看全部；true=按 sys_user.project_id 隔离，未绑定小区则不强制）', 0);

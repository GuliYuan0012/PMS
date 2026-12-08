-- ============================================================
-- V1__init.sql  物业管理系统初始结构
-- 依据：docs/03-数据库.md
-- 引擎：InnoDB   字符集：utf8mb4   排序规则：utf8mb4_0900_ai_ci
-- 约定：金额 BIGINT（分）；逻辑外键（不建物理 FK）；软删除靠状态位
-- ============================================================

-- ------------------------------------------------------------
-- 1. sys_user 用户账号
-- ------------------------------------------------------------
CREATE TABLE sys_user (
    id           BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    phone        VARCHAR(20)  NOT NULL COMMENT '登录手机号',
    password     VARCHAR(100) NOT NULL COMMENT 'BCrypt 哈希，禁止明文',
    real_name    VARCHAR(50)  NOT NULL COMMENT '真实姓名',
    user_type    VARCHAR(20)  NOT NULL COMMENT 'RESIDENT/STAFF/ADMIN',
    staff_role   VARCHAR(20)  NULL COMMENT 'CS/FINANCE/SECURITY/WORKER/MANAGER，STAFF 时必填',
    status       VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE/DISABLED/LOCKED',
    last_login_at DATETIME    NULL COMMENT '最近登录时间',
    created_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_user_phone (phone),
    KEY idx_user_type_status (user_type, status),
    CONSTRAINT ck_user_type   CHECK (user_type IN ('RESIDENT', 'STAFF', 'ADMIN')),
    CONSTRAINT ck_user_status CHECK (status IN ('ACTIVE', 'DISABLED', 'LOCKED')),
    CONSTRAINT ck_user_staff_role CHECK (staff_role IS NULL OR staff_role IN ('CS', 'FINANCE', 'SECURITY', 'WORKER', 'MANAGER'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '用户账号';

-- ------------------------------------------------------------
-- 2. house 房屋
-- ------------------------------------------------------------
CREATE TABLE house (
    id          BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
    building_no VARCHAR(20)   NOT NULL COMMENT '楼栋号',
    unit_no     VARCHAR(20)   NOT NULL COMMENT '单元号',
    room_no     VARCHAR(20)   NOT NULL COMMENT '房号',
    area        DECIMAL(10, 2) NOT NULL COMMENT '建筑面积（㎡），计费基数',
    status      VARCHAR(20)   NOT NULL DEFAULT 'NORMAL' COMMENT 'NORMAL/VACANT/DISABLED',
    created_at  DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at  DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_house_addr (building_no, unit_no, room_no),
    KEY idx_house_status (status),
    CONSTRAINT ck_house_status CHECK (status IN ('NORMAL', 'VACANT', 'DISABLED')),
    CONSTRAINT ck_house_area CHECK (area > 0)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '房屋';

-- ------------------------------------------------------------
-- 3. resident 住户关系
--    active_owner_key：一房一活跃业主
--    active_member_key：一人一房只有一条生效关系
-- ------------------------------------------------------------
CREATE TABLE resident (
    id                BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
    house_id          BIGINT      NOT NULL COMMENT 'house.id',
    user_id           BIGINT      NOT NULL COMMENT 'sys_user.id',
    role              VARCHAR(20) NOT NULL COMMENT 'OWNER/TENANT/FAMILY',
    status            VARCHAR(20) NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE/MOVED_OUT/REVOKED',
    start_date        DATE        NOT NULL COMMENT '生效日期',
    end_date          DATE        NULL COMMENT '失效日期，空表示长期',
    active_owner_key  BIGINT GENERATED ALWAYS AS (
        IF(role = 'OWNER' AND status = 'ACTIVE', house_id, NULL)
    ) STORED COMMENT '仅活跃业主参与唯一约束',
    active_member_key VARCHAR(64) GENERATED ALWAYS AS (
        IF(status = 'ACTIVE', CONCAT(house_id, ':', user_id), NULL)
    ) STORED COMMENT '生效关系的 房屋:用户 键',
    created_at        DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at        DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_active_owner (active_owner_key),
    UNIQUE KEY uk_active_member (active_member_key),
    KEY idx_resident_house (house_id, status),
    KEY idx_resident_user (user_id, status),
    CONSTRAINT ck_resident_role   CHECK (role IN ('OWNER', 'TENANT', 'FAMILY')),
    CONSTRAINT ck_resident_status CHECK (status IN ('ACTIVE', 'MOVED_OUT', 'REVOKED'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '住户关系';

-- ------------------------------------------------------------
-- 4. fee_item 费用项
-- ------------------------------------------------------------
CREATE TABLE fee_item (
    id             BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
    name           VARCHAR(50) NOT NULL COMMENT '费用项名称',
    charge_type    VARCHAR(20) NOT NULL COMMENT 'AREA 按面积 / FIXED 固定额',
    unit_price_fen BIGINT      NOT NULL COMMENT '单价（分）',
    enabled        TINYINT(1)  NOT NULL DEFAULT 1 COMMENT '是否启用',
    created_at     DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at     DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_fee_item_enabled (enabled),
    CONSTRAINT ck_fee_charge_type CHECK (charge_type IN ('AREA', 'FIXED')),
    CONSTRAINT ck_fee_price CHECK (unit_price_fen >= 0)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '费用项';

-- ------------------------------------------------------------
-- 5. bill 账单
--    active_bill_key：同一房屋同一账期只能有一张有效账单
--    （等价于"同一商品同时只能有一个已确认订单"）
-- ------------------------------------------------------------
CREATE TABLE bill (
    id                 BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
    house_id           BIGINT        NOT NULL COMMENT 'house.id',
    fee_item_id        BIGINT        NOT NULL COMMENT 'fee_item.id',
    `period`           CHAR(7)       NOT NULL COMMENT '账期 YYYY-MM',
    amount_fen         BIGINT        NOT NULL COMMENT '应缴金额（分）',
    paid_fen           BIGINT        NOT NULL DEFAULT 0 COMMENT '已收金额（分）',
    snapshot_area      DECIMAL(10, 2) NOT NULL COMMENT '出账时面积快照',
    snapshot_price_fen BIGINT        NOT NULL COMMENT '出账时单价快照（分）',
    due_date           DATE          NOT NULL COMMENT '缴费截止日',
    status             VARCHAR(20)   NOT NULL DEFAULT 'DRAFT' COMMENT '账单状态',
    active_bill_key    VARCHAR(64) GENERATED ALWAYS AS (
        IF(status = 'VOID', NULL, CONCAT(house_id, ':', `period`))
    ) STORED COMMENT '非作废账单的 房屋:账期 键',
    created_at         DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at         DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_active_bill (active_bill_key),
    KEY idx_bill_house_period (house_id, `period`),
    KEY idx_bill_status_due (status, due_date),
    CONSTRAINT ck_bill_status CHECK (status IN ('DRAFT', 'PENDING', 'PARTIAL', 'PAID', 'OVERDUE', 'WAIVED', 'VOID', 'REFUNDING', 'REFUNDED', 'DISPUTED')),
    CONSTRAINT ck_bill_amount CHECK (amount_fen >= 0),
    CONSTRAINT ck_bill_paid CHECK (paid_fen >= 0)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '账单';

-- ------------------------------------------------------------
-- 6. payment 支付流水
-- ------------------------------------------------------------
CREATE TABLE payment (
    id         BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
    bill_id    BIGINT      NOT NULL COMMENT 'bill.id',
    payer_id   BIGINT      NOT NULL COMMENT '付款人 sys_user.id',
    channel    VARCHAR(20) NOT NULL COMMENT 'WECHAT/ALIPAY/CASH/BANK',
    trade_no   VARCHAR(64) NOT NULL COMMENT '渠道交易号（幂等键）',
    amount_fen BIGINT      NOT NULL COMMENT '金额（分）',
    status     VARCHAR(20) NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/SUCCESS/FAILED/REFUNDING/REFUNDED',
    paid_at    DATETIME    NULL COMMENT '支付成功时间',
    created_at DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_payment_trade_no (trade_no),
    KEY idx_payment_bill (bill_id),
    KEY idx_payment_created (created_at),
    CONSTRAINT ck_payment_channel CHECK (channel IN ('WECHAT', 'ALIPAY', 'CASH', 'BANK')),
    CONSTRAINT ck_payment_status  CHECK (status IN ('PENDING', 'SUCCESS', 'FAILED', 'REFUNDING', 'REFUNDED')),
    CONSTRAINT ck_payment_amount  CHECK (amount_fen > 0)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '支付流水';

-- ------------------------------------------------------------
-- 7. repair_order 报修工单
-- ------------------------------------------------------------
CREATE TABLE repair_order (
    id           BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    house_id     BIGINT       NOT NULL COMMENT 'house.id',
    creator_id   BIGINT       NOT NULL COMMENT '提交人 sys_user.id',
    category     VARCHAR(20)  NOT NULL COMMENT 'WATER/ELECTRIC/ELEVATOR/DOOR/PUBLIC/OTHER',
    description  VARCHAR(500) NOT NULL COMMENT '问题描述',
    urgency      VARCHAR(10)  NOT NULL DEFAULT 'NORMAL' COMMENT 'NORMAL/EMERGENCY',
    source       VARCHAR(10)  NOT NULL DEFAULT 'RESIDENT' COMMENT 'RESIDENT/STAFF',
    status       VARCHAR(20)  NOT NULL DEFAULT 'PENDING' COMMENT '工单状态',
    assignee_id  BIGINT       NULL COMMENT '责任维修工',
    accepted_at  DATETIME     NULL COMMENT '接单时间',
    started_at   DATETIME     NULL COMMENT '到场开工时间',
    completed_at DATETIME     NULL COMMENT '完工时间',
    created_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_order_house_status (house_id, status),
    KEY idx_order_assignee_status (assignee_id, status),
    KEY idx_order_status_created (status, created_at),
    CONSTRAINT ck_order_category CHECK (category IN ('WATER', 'ELECTRIC', 'ELEVATOR', 'DOOR', 'PUBLIC', 'OTHER')),
    CONSTRAINT ck_order_urgency  CHECK (urgency IN ('NORMAL', 'EMERGENCY')),
    CONSTRAINT ck_order_source   CHECK (source IN ('RESIDENT', 'STAFF')),
    CONSTRAINT ck_order_status CHECK (status IN ('PENDING', 'ASSIGNED', 'ACCEPTED', 'IN_PROGRESS', 'WAITING_PARTS', 'NO_ACCESS', 'PENDING_ACCEPT', 'COMPLETED', 'CLOSED', 'CANCELED', 'MERGED'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '报修工单';

-- ------------------------------------------------------------
-- 8. repair_order_log 工单流转记录（只追加）
-- ------------------------------------------------------------
CREATE TABLE repair_order_log (
    id          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    order_id    BIGINT       NOT NULL COMMENT 'repair_order.id',
    action      VARCHAR(30)  NOT NULL COMMENT '动作',
    from_status VARCHAR(20)  NULL COMMENT '变更前状态',
    to_status   VARCHAR(20)  NOT NULL COMMENT '变更后状态',
    operator_id BIGINT       NOT NULL COMMENT '操作人',
    remark      VARCHAR(500) NULL COMMENT '备注/原因',
    created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_log_order (order_id, created_at),
    CONSTRAINT ck_log_action CHECK (action IN ('SUBMIT', 'ASSIGN', 'ACCEPT', 'REJECT', 'START', 'SUSPEND', 'RESUME', 'NO_ACCESS', 'COMPLETE', 'ACCEPTANCE', 'ACCEPTANCE_REJECT', 'CANCEL', 'MERGE', 'INVALIDATE'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '工单流转记录';

-- ------------------------------------------------------------
-- 9. attachment 附件
-- ------------------------------------------------------------
CREATE TABLE attachment (
    id           BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    biz_type     VARCHAR(20)  NOT NULL COMMENT 'REPAIR_ORDER/ACCEPTANCE/INCIDENT/NOTICE',
    biz_id       BIGINT       NOT NULL COMMENT '业务主键（多态）',
    file_name    VARCHAR(200) NOT NULL COMMENT '原始文件名',
    file_path    VARCHAR(500) NOT NULL COMMENT '相对路径',
    content_type VARCHAR(100) NULL COMMENT 'MIME 类型',
    size_bytes   BIGINT       NULL COMMENT '文件大小',
    uploader_id  BIGINT       NOT NULL COMMENT '上传人',
    created_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_attachment_biz (biz_type, biz_id),
    CONSTRAINT ck_attachment_biz_type CHECK (biz_type IN ('REPAIR_ORDER', 'ACCEPTANCE', 'INCIDENT', 'NOTICE'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '附件';

-- ------------------------------------------------------------
-- 10. visitor 访客记录
-- ------------------------------------------------------------
CREATE TABLE visitor (
    id            BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
    house_id      BIGINT      NOT NULL COMMENT '被访房屋',
    visitor_name  VARCHAR(50) NOT NULL COMMENT '访客姓名',
    visitor_phone VARCHAR(20) NOT NULL COMMENT '访客手机号',
    pass_code     VARCHAR(32) NULL COMMENT '通行二维码令牌',
    visit_at      DATETIME    NOT NULL COMMENT '预约/到访时间',
    status        VARCHAR(20) NOT NULL DEFAULT 'REGISTERED' COMMENT 'REGISTERED/APPROVED/ENTERED/LEFT/EXPIRED/REJECTED',
    operator_id   BIGINT      NULL COMMENT '放行保安',
    created_at    DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at    DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_visitor_pass (pass_code),
    KEY idx_visitor_house_time (house_id, visit_at),
    CONSTRAINT ck_visitor_status CHECK (status IN ('REGISTERED', 'APPROVED', 'ENTERED', 'LEFT', 'EXPIRED', 'REJECTED'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '访客记录';

-- ------------------------------------------------------------
-- 11. incident 异常事件
-- ------------------------------------------------------------
CREATE TABLE incident (
    id          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    title       VARCHAR(100) NOT NULL COMMENT '事件标题',
    content     VARCHAR(500) NULL COMMENT '详细描述',
    level       VARCHAR(10)  NOT NULL DEFAULT 'NORMAL' COMMENT 'NORMAL/URGENT',
    status      VARCHAR(20)  NOT NULL DEFAULT 'OPEN' COMMENT 'OPEN/HANDLING/CLOSED',
    reporter_id BIGINT       NOT NULL COMMENT '上报人',
    created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_incident_status (status, created_at),
    CONSTRAINT ck_incident_level  CHECK (level IN ('NORMAL', 'URGENT')),
    CONSTRAINT ck_incident_status CHECK (status IN ('OPEN', 'HANDLING', 'CLOSED'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '异常事件';

-- ------------------------------------------------------------
-- 12. notice 公告
-- ------------------------------------------------------------
CREATE TABLE notice (
    id           BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    title        VARCHAR(100) NOT NULL COMMENT '标题',
    content      TEXT         NOT NULL COMMENT '正文',
    scope_type   VARCHAR(10)  NOT NULL COMMENT 'ALL/BUILDING',
    scope_value  VARCHAR(20)  NULL COMMENT '楼栋号，BUILDING 时必填',
    publisher_id BIGINT       NOT NULL COMMENT '发布人',
    published_at DATETIME     NOT NULL COMMENT '发布时间',
    status       VARCHAR(20)  NOT NULL DEFAULT 'DRAFT' COMMENT 'DRAFT/PUBLISHED/REVOKED',
    created_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_notice_scope_time (status, scope_type, published_at),
    CONSTRAINT ck_notice_scope CHECK (scope_type IN ('ALL', 'BUILDING')),
    CONSTRAINT ck_notice_status CHECK (status IN ('DRAFT', 'PUBLISHED', 'REVOKED'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '公告';

-- ------------------------------------------------------------
-- 13. repair_material 维修材料明细
-- ------------------------------------------------------------
CREATE TABLE repair_material (
    id             BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    order_id       BIGINT       NOT NULL COMMENT 'repair_order.id',
    material_name  VARCHAR(100) NOT NULL COMMENT '材料名称',
    quantity       INT          NOT NULL COMMENT '数量',
    unit_price_fen BIGINT       NOT NULL COMMENT '单价（分）',
    amount_fen     BIGINT GENERATED ALWAYS AS (quantity * unit_price_fen) STORED COMMENT '小计（分），库计算',
    remark         VARCHAR(200) NULL COMMENT '备注',
    created_at     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_material_order (order_id),
    KEY idx_material_name (material_name),
    CONSTRAINT ck_material_quantity CHECK (quantity > 0),
    CONSTRAINT ck_material_price CHECK (unit_price_fen >= 0)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '维修材料明细';

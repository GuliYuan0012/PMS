/**
 * 状态机状态色板映射：每个状态机一套，统一由 StatusBadge 渲染。
 * tone：primary | secondary | success | warning | danger | info | neutral
 * 颜色令牌见 styles/tokens.css（--pms-color-*）
 */
export const STATUS_MODULES = Object.freeze({
  REPAIR_ORDER: '工单',
  VISITOR: '访客预约',
  INSPECTION_TASK: '巡检任务',
  INVOICE: '发票',
  LEASE_CONTRACT: '租赁合同',
  RENOVATION: '装修备案',
  BILL: '账单',
  PAYMENT: '支付流水',
  KEY_RECORD: '钥匙',
  DEVICE: '设备',
  PROJECT: '小区',
  USER: '用户',
  LOGIN_RESULT: '登录结果',
  ROOM: '房间',
  CREDIT_LEVEL: '信用等级'
})

export const STATUS_PALETTES = Object.freeze({
  // 工单：待处理=warning，在办=primary，等待=warning，异常=danger，终态=success/neutral
  REPAIR_ORDER: Object.freeze({
    PENDING: { label: '待受理', tone: 'warning' },
    ASSIGNED: { label: '已派单', tone: 'info' },
    ACCEPTED: { label: '已接单', tone: 'primary' },
    IN_PROGRESS: { label: '处理中', tone: 'primary' },
    WAITING_PARTS: { label: '等待配件', tone: 'warning' },
    NO_ACCESS: { label: '无法进入', tone: 'danger' },
    PENDING_ACCEPT: { label: '待验收', tone: 'secondary' },
    COMPLETED: { label: '已完成', tone: 'success' },
    CLOSED: { label: '已关闭', tone: 'neutral' },
    CANCELED: { label: '已取消', tone: 'neutral' },
    MERGED: { label: '已合并', tone: 'neutral' }
  }),
  // 访客预约：待审核 warning，已通过 primary，已入场 success，已拒绝 danger，已过期 neutral
  VISITOR: Object.freeze({
    REGISTERED: { label: '待审核', tone: 'warning' },
    APPROVED: { label: '已通过', tone: 'primary' },
    ENTERED: { label: '已入场', tone: 'success' },
    REJECTED: { label: '已拒绝', tone: 'danger' },
    EXPIRED: { label: '已过期', tone: 'neutral' },
    LEFT: { label: '已离开', tone: 'neutral' }
  }),
  // 巡检任务
  INSPECTION_TASK: Object.freeze({
    PENDING: { label: '待巡检', tone: 'warning' },
    IN_PROGRESS: { label: '巡检中', tone: 'primary' },
    COMPLETED: { label: '已完成', tone: 'success' },
    CANCELED: { label: '已取消', tone: 'neutral' }
  }),
  // 发票
  INVOICE: Object.freeze({
    PENDING: { label: '待开票', tone: 'warning' },
    ISSUED: { label: '已开票', tone: 'success' },
    CANCELED: { label: '已作废', tone: 'neutral' }
  }),
  // 租赁合同
  LEASE_CONTRACT: Object.freeze({
    ACTIVE: { label: '生效中', tone: 'success' },
    EXPIRED: { label: '已到期', tone: 'neutral' },
    TERMINATED: { label: '已终止', tone: 'danger' }
  }),
  // 装修
  RENOVATION: Object.freeze({
    REGISTERED: { label: '已登记', tone: 'warning' },
    CONSTRUCTION: { label: '施工中', tone: 'primary' },
    ACCEPTED: { label: '已验收', tone: 'success' },
    VIOLATION: { label: '违规', tone: 'danger' },
    REJECTED: { label: '已驳回', tone: 'danger' }
  }),
  // 账单（非状态机，与前端既有 statusType 一致）
  BILL: Object.freeze({
    PENDING: { label: '待缴费', tone: 'warning' },
    PARTIAL: { label: '部分缴费', tone: 'secondary' },
    PAID: { label: '已缴清', tone: 'success' },
    OVERDUE: { label: '已逾期', tone: 'danger' },
    VOID: { label: '已作废', tone: 'neutral' }
  }),
  // 支付流水
  PAYMENT: Object.freeze({
    PENDING: { label: '待确认', tone: 'warning' },
    SUCCESS: { label: '支付成功', tone: 'success' },
    COMPLETED: { label: '已完成', tone: 'success' },
    FAILED: { label: '支付失败', tone: 'danger' },
    CANCELED: { label: '已取消', tone: 'neutral' },
    REFUNDED: { label: '已退款', tone: 'info' }
  }),
  // 钥匙
  KEY_RECORD: Object.freeze({
    IN_STOCK: { label: '在库', tone: 'success' },
    LENT: { label: '已借出', tone: 'warning' }
  }),
  // 小区
  PROJECT: Object.freeze({
    ENABLED: { label: '启用', tone: 'success' },
    DISABLED: { label: '停用', tone: 'neutral' }
  }),
  // 用户
  USER: Object.freeze({
    ACTIVE: { label: '正常', tone: 'success' },
    DISABLED: { label: '已禁用', tone: 'danger' },
    LOCKED: { label: '已锁定', tone: 'warning' }
  }),
  // 登录结果
  LOGIN_RESULT: Object.freeze({
    SUCCESS: { label: '成功', tone: 'success' },
    FAIL: { label: '失败', tone: 'danger' },
    LOCKED: { label: '锁定', tone: 'warning' }
  }),
  // 信用等级（卖家信用）
  CREDIT_LEVEL: Object.freeze({
    新手: { label: '新手', tone: 'neutral' },
    良好: { label: '良好', tone: 'primary' },
    优秀: { label: '优秀', tone: 'success' },
    卓越: { label: '卓越', tone: 'warning' }
  }),
  // 房间
  ROOM: Object.freeze({
    VACANT: { label: '空置', tone: 'neutral' },
    OCCUPIED: { label: '已入住', tone: 'success' },
    SOLD_UNOCCUPIED: { label: '已售未入住', tone: 'warning' },
    NORMAL: { label: '已入住', tone: 'success' }
  }),
  // 设备
  DEVICE: Object.freeze({
    NORMAL: { label: '正常', tone: 'success' },
    REPAIRING: { label: '维修中', tone: 'warning' },
    DISABLED: { label: '停用', tone: 'neutral' },
    SCRAPPED: { label: '报废', tone: 'danger' }
  })
})

/** 查询状态展示信息；未登记的状态兜底为灰色 neutral + 原始值 */
export function statusInfo(module, status) {
  const palette = STATUS_PALETTES[module]
  const item = palette && status != null ? palette[String(status).toUpperCase()] : null
  if (item) return item
  return { label: status || '未知', tone: 'neutral' }
}

/** 模块下拉选项 */
export function statusModuleOptions() {
  return Object.entries(STATUS_MODULES).map(([value, label]) => ({ value, label }))
}

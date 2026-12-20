/**
 * 状态文案唯一映射表（前端集中维护）。
 *
 * 规则：
 * - 与后端枚举 / flow_state 对齐；文案只在这里维护，页面禁止散落状态硬编码。
 * - scene='resident' 为住户端简化文案；scene='admin' 为物业员工/系统管理员文案。
 * - 未登记的状态统一兜底「处理中」；管理端可通过 StatusBadge 的 title 查看原始状态码。
 * - REPAIR_ORDER.REVIEWED 为依据 repair_review 派生的前端展示态，不是后端 flow_state。
 */
export const STATUS_FALLBACK_LABEL = '处理中'

const item = (label, tone) => Object.freeze({ label, tone })

/** 模块名 → 中文名（用于下拉/筛选/文档）。 */
export const STATUS_MODULES = Object.freeze({
  REPAIR_ORDER: '工单',
  VISITOR: '访客预约',
  BILL: '账单',
  PAYMENT: '支付流水',
  INSPECTION_TASK: '巡检任务',
  INSPECTION_PLAN: '巡检计划',
  INSPECTION_RESULT: '巡检结果',
  INVOICE: '发票',
  LEASE_CONTRACT: '租赁合同',
  RENOVATION: '装修备案',
  NOTICE: '公告',
  JOB: '定时任务',
  KEY_RECORD: '钥匙',
  DEVICE: '设备',
  PROJECT: '小区',
  USER: '用户',
  LOGIN_RESULT: '登录结果',
  ROOM: '房间',
  HOUSE_STATUS: '房屋',
  RESIDENT_STATUS: '住户关系',
  CREDIT_LEVEL: '信用等级'
})

const module = (admin, residentOverrides = {}) => Object.freeze({
  admin: Object.freeze(admin),
  resident: Object.freeze({ ...admin, ...residentOverrides })
})

export const STATUS_MAP = Object.freeze({
  // 工单：后端 flow_state 共 11 个状态；住户端折叠为 已提交/已派单/维修中/已完成/已评价（取消/合并保留真实文案）
  REPAIR_ORDER: module({
    PENDING: item('待受理', 'warning'),
    ASSIGNED: item('已派单', 'info'),
    ACCEPTED: item('已接单', 'primary'),
    IN_PROGRESS: item('处理中', 'primary'),
    WAITING_PARTS: item('等待配件', 'warning'),
    NO_ACCESS: item('无法入户', 'danger'),
    PENDING_ACCEPT: item('待验收', 'secondary'),
    COMPLETED: item('已完成', 'success'),
    CLOSED: item('已关闭', 'neutral'),
    CANCELED: item('已取消', 'neutral'),
    MERGED: item('已合并', 'neutral'),
    REVIEWED: item('已评价', 'success')
  }, {
    PENDING: item('已提交', 'warning'),
    ASSIGNED: item('已派单', 'info'),
    ACCEPTED: item('维修中', 'primary'),
    IN_PROGRESS: item('维修中', 'primary'),
    WAITING_PARTS: item('维修中', 'primary'),
    NO_ACCESS: item('维修中', 'primary'),
    PENDING_ACCEPT: item('维修中', 'primary'),
    COMPLETED: item('已完成', 'success'),
    CLOSED: item('已完成', 'success'),
    CANCELED: item('已取消', 'neutral'),
    MERGED: item('已合并', 'neutral'),
    REVIEWED: item('已评价', 'success')
  }),

  // 账单：核心 4 状态 待缴/部分缴纳/已缴/逾期；草稿/作废/争议为管理端扩展态
  BILL: module({
    PENDING: item('待缴', 'warning'),
    PARTIAL: item('部分缴纳', 'secondary'),
    PAID: item('已缴', 'success'),
    OVERDUE: item('逾期', 'danger'),
    DRAFT: item('草稿', 'neutral'),
    VOID: item('已作废', 'neutral'),
    DISPUTED: item('有争议', 'danger')
  }),

  // 支付流水：处理中/成功/已取消；失败/退款保留准确扩展文案
  PAYMENT: module({
    PENDING: item('处理中', 'warning'),
    SUCCESS: item('成功', 'success'),
    COMPLETED: item('成功', 'success'),
    FAILED: item('支付失败', 'danger'),
    CANCELED: item('已取消', 'neutral'),
    REFUNDED: item('已退款', 'info')
  }),

  // 访客：待审核/已通过/已到访/已过期；已拒绝为后端扩展态
  VISITOR: module({
    REGISTERED: item('待审核', 'warning'),
    APPROVED: item('已通过', 'primary'),
    ENTERED: item('已到访', 'success'),
    REJECTED: item('已拒绝', 'danger'),
    EXPIRED: item('已过期', 'neutral')
  }),

  INSPECTION_TASK: module({
    PENDING: item('待巡检', 'warning'),
    IN_PROGRESS: item('巡检中', 'primary'),
    COMPLETED: item('已完成', 'success'),
    CANCELED: item('已取消', 'neutral')
  }),
  INSPECTION_PLAN: module({
    ACTIVE: item('启用', 'success'),
    PAUSED: item('暂停', 'neutral')
  }),
  INSPECTION_RESULT: module({
    NORMAL: item('正常', 'success'),
    ABNORMAL: item('异常', 'danger')
  }),

  INVOICE: module({
    PENDING: item('待开票', 'warning'),
    ISSUED: item('已开票', 'success'),
    CANCELED: item('已作废', 'neutral')
  }),
  LEASE_CONTRACT: module({
    ACTIVE: item('生效中', 'success'),
    EXPIRED: item('已到期', 'warning'),
    TERMINATED: item('已终止', 'neutral')
  }),
  RENOVATION: module({
    REGISTERED: item('已登记', 'warning'),
    CONSTRUCTION: item('施工中', 'primary'),
    ACCEPTED: item('已验收', 'success'),
    VIOLATION: item('违规', 'danger'),
    REJECTED: item('已驳回', 'danger')
  }),
  NOTICE: module({
    DRAFT: item('草稿', 'neutral'),
    PUBLISHED: item('已发布', 'success'),
    REVOKED: item('已撤回', 'warning')
  }),
  JOB: module({
    SUCCESS: item('成功', 'success'),
    FAILED: item('失败', 'danger'),
    SKIPPED: item('跳过', 'warning')
  }),
  KEY_RECORD: module({
    IN_STOCK: item('在库', 'success'),
    LENT: item('借出中', 'warning')
  }),
  DEVICE: module({
    NORMAL: item('正常', 'success'),
    REPAIRING: item('维修中', 'warning'),
    DISABLED: item('停用', 'neutral'),
    SCRAPPED: item('报废', 'danger')
  }),
  PROJECT: module({
    ENABLED: item('启用', 'success'),
    DISABLED: item('停用', 'neutral')
  }),
  USER: module({
    ACTIVE: item('正常', 'success'),
    DISABLED: item('已禁用', 'danger'),
    LOCKED: item('已锁定', 'warning')
  }),
  LOGIN_RESULT: module({
    SUCCESS: item('成功', 'success'),
    FAIL: item('失败', 'danger'),
    LOCKED: item('锁定', 'warning')
  }),
  ROOM: module({
    VACANT: item('空置', 'neutral'),
    OCCUPIED: item('已入住', 'success'),
    SOLD_UNOCCUPIED: item('已售未入住', 'warning'),
    NORMAL: item('已入住', 'success')
  }),
  HOUSE_STATUS: module({
    NORMAL: item('已入住', 'success'),
    OCCUPIED: item('已入住', 'success'),
    VACANT: item('空置', 'neutral'),
    SOLD_UNOCCUPIED: item('已售未入住', 'warning'),
    DISABLED: item('停用', 'neutral')
  }),
  RESIDENT_STATUS: module({
    ACTIVE: item('生效中', 'success'),
    MOVED_OUT: item('已搬离', 'neutral'),
    REVOKED: item('已撤销', 'neutral')
  }),
  CREDIT_LEVEL: module({
    新手: item('新手', 'neutral'),
    良好: item('良好', 'primary'),
    优秀: item('优秀', 'success'),
    卓越: item('卓越', 'warning')
  })
})

/** 兼容旧版 StatusBadge/Dashboard 使用的扁平管理端色板。 */
export const STATUS_PALETTES = Object.freeze(
  Object.fromEntries(
    Object.entries(STATUS_MAP).map(([moduleName, scenes]) => [moduleName, scenes.admin])
  )
)

function normalize(status) {
  return status === null || status === undefined ? '' : String(status).trim().toUpperCase()
}

function lookup(moduleName, status, scene) {
  const scenes = STATUS_MAP[moduleName]
  if (!scenes) return null
  const code = normalize(status)
  const table = scene === 'resident' ? scenes.resident : scenes.admin
  return table[code] || null
}

/**
 * 查询状态展示信息。
 * @param {string} moduleName 模块名（STATUS_MODULES 的 key）
 * @param {string|number} status 后端状态码
 * @param {'admin'|'resident'} scene 展示场景
 * @returns {{label:string,tone:string,code:string,scene:string,known:boolean,adminLabel:string}}
 */
export function statusInfo(moduleName, status, scene = 'admin') {
  const effectiveScene = scene === 'resident' ? 'resident' : 'admin'
  const info = lookup(moduleName, status, effectiveScene)
  const adminInfo = lookup(moduleName, status, 'admin')
  const code = status === null || status === undefined ? '' : String(status)
  if (!info) {
    return {
      label: STATUS_FALLBACK_LABEL,
      tone: 'neutral',
      code,
      scene: effectiveScene,
      known: false,
      adminLabel: STATUS_FALLBACK_LABEL
    }
  }
  return {
    ...info,
    code,
    scene: effectiveScene,
    known: true,
    adminLabel: adminInfo ? adminInfo.label : info.label
  }
}

/** 只取中文文案；未知状态兜底「处理中」。 */
export function statusLabel(moduleName, status, scene = 'admin') {
  return statusInfo(moduleName, status, scene).label
}

/** 模块状态下拉/筛选选项；可按后端状态码顺序显式传入 codes。 */
export function statusOptions(moduleName, scene = 'admin', codes) {
  const scenes = STATUS_MAP[moduleName]
  if (!scenes) return []
  const table = scene === 'resident' ? scenes.resident : scenes.admin
  const values = codes && codes.length ? codes : Object.keys(table)
  return values.map((value) => ({
    value,
    label: statusLabel(moduleName, value, scene)
  }))
}

/** 模块下拉选项（旧接口，保留给通用筛选器）。 */
export function statusModuleOptions() {
  return Object.entries(STATUS_MODULES).map(([value, label]) => ({ value, label }))
}

/**
 * 工单在住户端的展示态：已完成且已评价 → REVIEWED（已评价）。
 * 页面只传工单对象，不自行判断状态码。
 */
const BILL_UNPAID_CODES = new Set(['PENDING', 'PARTIAL', 'OVERDUE'])

/** 账单是否仍需缴费（与后端可缴费状态一致）。 */
export function isBillUnpaid(status) {
  return BILL_UNPAID_CODES.has(String(status || '').toUpperCase())
}

const REPAIR_TERMINAL_CODES = new Set(['COMPLETED', 'CLOSED', 'CANCELED', 'MERGED', 'REVIEWED'])

/** 住户报修列表状态 tab 分组：processing（处理中）/ completed（已完成）。 */
export function orderStatusGroup(order) {
  return REPAIR_TERMINAL_CODES.has(orderDisplayStatus(order)) ? 'completed' : 'processing'
}

export function orderDisplayStatus(order) {
  if (!order) return ''
  const reviewed = order.reviewed === true || order._reviewed === true
  return reviewed && (order.status === 'COMPLETED' || order.status === 'CLOSED')
    ? 'REVIEWED'
    : order.status
}

// 统一的枚举 → 中文显示映射（页面只展示中文，接口仍用英文枚举）

export const ORDER_STATUS = {
  PENDING: '待受理',
  ASSIGNED: '已派单',
  ACCEPTED: '已接单',
  IN_PROGRESS: '处理中',
  WAITING_PARTS: '等待配件',
  NO_ACCESS: '无法入户',
  PENDING_ACCEPT: '待验收',
  COMPLETED: '已完成',
  CLOSED: '已关闭',
  CANCELED: '已撤销',
  INVALIDATED: '已作废',
  MERGED: '已合并'
}

export const ORDER_CATEGORY = {
  WATER: '水暖',
  ELECTRIC: '电气',
  DOOR: '门窗',
  OTHER: '其他'
}

export const ORDER_URGENCY = {
  NORMAL: '普通',
  URGENT: '紧急',
  EMERGENCY: '特急'
}

export const HOUSE_STATUS = {
  NORMAL: '已入住',
  OCCUPIED: '已入住',
  VACANT: '空置',
  SOLD_UNOCCUPIED: '已售未入住',
  DISABLED: '停用'
}

export const RESIDENT_STATUS = {
  ACTIVE: '生效中',
  MOVED_OUT: '已搬离',
  REVOKED: '已撤销'
}

export const PAYMENT_STATUS = {
  PENDING: '待确认',
  SUCCESS: '已收款',
  COMPLETED: '已完成',
  FAILED: '已驳回',
  CANCELED: '已取消',
  REFUNDING: '退款中',
  REFUNDED: '已退款'
}

export const PAYMENT_CHANNEL = {
  WECHAT: '微信',
  ALIPAY: '支付宝',
  CASH: '现金',
  BANK: '银行转账'
}

export const BILL_STATUS = {
  PENDING: '待缴费',
  PARTIAL: '部分缴纳',
  PAID: '已缴清',
  OVERDUE: '已逾期',
  WAIVED: '已减免',
  VOID: '已作废',
  REFUNDING: '退款中',
  REFUNDED: '已退款',
  DISPUTED: '有争议'
}

export const USER_STATUS = {
  ACTIVE: '正常',
  DISABLED: '已禁用',
  LOCKED: '已锁定'
}

export const CHARGE_TYPE = {
  AREA: '按面积',
  FIXED: '固定金额',
  METER: '按表计费'
}

export const RESIDENT_ROLE = {
  OWNER: '业主',
  FAMILY: '家庭成员',
  TENANT: '租户'
}

/** 取中文标签，缺省回落原值与「—」 */
export function label(map, key) {
  if (key === null || key === undefined || key === '') {
    return '—'
  }
  return map[key] || key
}

// 统一的枚举 → 中文显示映射（页面只展示中文，接口仍用英文枚举）

export const ORDER_CATEGORY = {
  WATER: '水暖',
  ELECTRIC: '电气',
  ELEVATOR: '电梯',
  DOOR: '门窗',
  PUBLIC: '公共设施',
  OTHER: '其他'
}

export const ORDER_URGENCY = {
  NORMAL: '普通',
  URGENT: '紧急',
  EMERGENCY: '特急'
}

export const PAYMENT_CHANNEL = {
  WECHAT: '微信',
  ALIPAY: '支付宝',
  CASH: '现金',
  BANK: '银行转账'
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

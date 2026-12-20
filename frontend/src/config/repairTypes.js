import { ORDER_CATEGORY } from '@/utils/labels'

/** 住户报修类型（值沿用后端 category 枚举；图标/标签供报修表单与列表复用）。 */
export const REPAIR_TYPES = Object.freeze([
  Object.freeze({ value: 'WATER', icon: 'droplet', hint: '水管 / 漏水' }),
  Object.freeze({ value: 'ELECTRIC', icon: 'bolt', hint: '电路 / 灯具' }),
  Object.freeze({ value: 'ELEVATOR', icon: 'elevator', hint: '电梯故障' }),
  Object.freeze({ value: 'DOOR', icon: 'door', hint: '门窗损坏' }),
  Object.freeze({ value: 'PUBLIC', icon: 'building', hint: '公共区域' }),
  Object.freeze({ value: 'OTHER', icon: 'dots', hint: '其他问题' })
])

export const REPAIR_TYPE_MAP = Object.freeze(
  Object.fromEntries(
    REPAIR_TYPES.map((type) => [
      type.value,
      Object.freeze({ ...type, label: ORDER_CATEGORY[type.value] || type.value })
    ])
  )
)

export function repairTypeOf(category) {
  return REPAIR_TYPE_MAP[category] || { value: category, icon: 'dots', label: ORDER_CATEGORY[category] || '其他', hint: '' }
}

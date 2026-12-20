/** 工作台卡片跳转参数（集中维护；列表页读取 query 自动带筛选条件）。 */

function pad(n) {
  return String(n).padStart(2, '0')
}

/** 本地日期 YYYY-MM-DD（巡检今日待办按本地自然日判断）。 */
export function localDateText(date = new Date()) {
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`
}

/** 与经营看板默认时间范围一致：近 5 个月 + 当月。 */
export function defaultMonthRange(date = new Date()) {
  const end = `${date.getFullYear()}-${pad(date.getMonth() + 1)}`
  const startDate = new Date(date.getFullYear(), date.getMonth() - 5, 1)
  const start = `${startDate.getFullYear()}-${pad(startDate.getMonth() + 1)}`
  return { startMonth: start, endMonth: end }
}

export function buildWorkbenchLinks(date = new Date()) {
  const plannedDate = localDateText(date)
  const { startMonth, endMonth } = defaultMonthRange(date)
  return {
    orders: { path: '/admin/orders', query: { status: 'PENDING' } },
    payments: { path: '/admin/bills', query: { view: 'payments', status: 'SUCCESS' } },
    visitors: { path: '/admin/visitors', query: { status: 'REGISTERED' } },
    inspections: {
      path: '/admin/inspections',
      query: { tab: 'tasks', status: 'PENDING', plannedDate }
    },
    arrears: {
      path: '/admin/finance-report',
      query: { focus: 'arrears', startMonth, endMonth }
    }
  }
}

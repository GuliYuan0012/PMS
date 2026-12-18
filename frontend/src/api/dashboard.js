import request from './request'

/** 经营看板聚合数据（超管 / 物业经理） */
export function dashboardOverview(params) {
  return request.get('/admin/dashboard/overview', { params })
}

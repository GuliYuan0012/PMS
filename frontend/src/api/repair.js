import request from './request'

/** 工单（映射"商品"）列表，sort: comprehensive | latest | price_asc */
export function listRepairOrders(params) {
  return request.get('/repair-orders', { params })
}

/** 卖家自查信用分 */
export function fetchMyScore() {
  return request.get('/me/score')
}
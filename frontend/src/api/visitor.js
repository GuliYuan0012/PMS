import request from './request'

// ---------- 住户端 ----------
export function myHouses() {
  return request.get('/houses/my')
}

export function myVisitors(params) {
  return request.get('/visitors/my', { params })
}

export function registerVisitor(payload) {
  return request.post('/visitors', payload)
}

export function cancelVisitor(id) {
  return request.post(`/visitors/${id}/cancel`)
}

// ---------- 管理端 ----------
export function adminVisitors(params) {
  return request.get('/admin/visitors', { params })
}

export function approveVisitor(id) {
  return request.post(`/admin/visitors/${id}/approve`)
}

export function rejectVisitor(id, reason) {
  // 既有审核接口路径不变；理由由前端必填校验并随请求体提交
  return request.post(`/admin/visitors/${id}/reject`, reason ? { reason } : undefined)
}

export function verifyVisitor(passCode) {
  return request.post('/admin/visitors/verify', { passCode })
}

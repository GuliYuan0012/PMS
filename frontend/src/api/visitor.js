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

export function rejectVisitor(id) {
  return request.post(`/admin/visitors/${id}/reject`)
}

export function verifyVisitor(passCode) {
  return request.post('/admin/visitors/verify', { passCode })
}

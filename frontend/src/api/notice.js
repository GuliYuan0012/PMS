import request from './request'

// ---------- 住户端 ----------
export function myNotices(params) {
  return request.get('/notices', { params })
}

export function noticeDetail(id) {
  return request.get(`/notices/${id}`)
}

// ---------- 管理端 ----------
export function adminNotices(params) {
  return request.get('/admin/notices', { params })
}

export function adminNoticeDetail(id) {
  return request.get(`/admin/notices/${id}`)
}

export function createNotice(payload) {
  return request.post('/admin/notices', payload)
}

export function updateNotice(id, payload) {
  return request.put(`/admin/notices/${id}`, payload)
}

export function publishNotice(id) {
  return request.post(`/admin/notices/${id}/publish`)
}

export function revokeNotice(id) {
  return request.post(`/admin/notices/${id}/revoke`)
}

export function deleteNotice(id) {
  return request.delete(`/admin/notices/${id}`)
}

export function noticeReads(id) {
  return request.get(`/admin/notices/${id}/reads`)
}

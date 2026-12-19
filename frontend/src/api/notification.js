import request from './request'

export function listNotifications(params) {
  return request.get('/notifications', { params })
}

export function unreadNotificationCount() {
  return request.get('/notifications/unread-count')
}

export function markNotificationRead(id) {
  return request.post(`/notifications/${id}/read`)
}

export function readAllNotifications() {
  return request.post('/notifications/read-all')
}

export function readBatchNotifications(ids) {
  return request.post('/notifications/read-batch', { ids })
}

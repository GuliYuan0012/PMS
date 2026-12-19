import request from './request'

export function listConfigs() {
  return request.get('/admin/configs')
}

export function createConfig(payload) {
  return request.post('/admin/configs', payload)
}

export function updateConfig(key, payload) {
  return request.put(`/admin/configs/${encodeURIComponent(key)}`, payload)
}

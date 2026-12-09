import request from './request'

export function getRankingConfig() {
  return request.get('/admin/ranking-config')
}

export function updateRankingConfig(payload) {
  return request.put('/admin/ranking-config', payload)
}
import request from './request'

/**
 * 健康检查：验证前端能否连通后端。
 * @returns {Promise<{status: string, time: string}>}
 */
export function getHealth() {
  return request.get('/health')
}

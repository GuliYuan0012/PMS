import request from './request'

/** 只读数据一致性校验（超管/审计） */
export function checkConsistency() {
  return request.get('/admin/consistency-check')
}

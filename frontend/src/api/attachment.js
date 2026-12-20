import request from './request'

/** 统一附件上传（POST /api/attachments，FormData） */
export function uploadAttachment(file, bizType, bizId) {
  const fd = new FormData()
  fd.append('file', file)
  fd.append('bizType', bizType)
  fd.append('bizId', String(bizId))
  return request.post('/attachments', fd)
}

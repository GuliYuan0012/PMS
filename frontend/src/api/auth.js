import request from './request'

/** 登录，返回 { token, tokenType, expiresInSeconds, user } */
export function login(data) {
  return request.post('/auth/login', data)
}

/** 注册，返回用户信息 */
export function register(data) {
  return request.post('/auth/register', data)
}

/** 当前登录人 */
export function fetchMe() {
  return request.get('/auth/me')
}
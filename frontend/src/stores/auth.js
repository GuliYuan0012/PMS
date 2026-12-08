import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import { login as loginApi, register as registerApi } from '@/api/auth'
import { TOKEN_KEY, USER_KEY } from '@/api/request'

/**
 * 认证状态：Token 与用户信息同时存 Pinia 与 localStorage。
 * localStorage 用于刷新页面后恢复会话，Pinia 用于响应式渲染。
 */
export const useAuthStore = defineStore('auth', () => {
  const token = ref(localStorage.getItem(TOKEN_KEY) || '')
  const user = ref(readUser())

  function readUser() {
    try {
      return JSON.parse(localStorage.getItem(USER_KEY) || 'null')
    } catch {
      return null
    }
  }

  const isLoggedIn = computed(() => Boolean(token.value))
  const role = computed(() => user.value?.role || '')
  const permissions = computed(() => user.value?.permissions || [])

  function setSession(newToken, newUser) {
    token.value = newToken
    user.value = newUser
    localStorage.setItem(TOKEN_KEY, newToken)
    localStorage.setItem(USER_KEY, JSON.stringify(newUser))
  }

  async function login(form) {
    const data = await loginApi(form)
    setSession(data.token, data.user)
    return data
  }

  async function register(form) {
    return registerApi(form)
  }

  function logout() {
    token.value = ''
    user.value = null
    localStorage.removeItem(TOKEN_KEY)
    localStorage.removeItem(USER_KEY)
  }

  function hasRole(...roles) {
    return roles.includes(role.value)
  }

  return { token, user, isLoggedIn, role, permissions, login, register, logout, hasRole }
})
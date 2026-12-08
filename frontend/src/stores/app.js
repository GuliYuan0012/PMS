import { defineStore } from 'pinia'
import { ref } from 'vue'

/**
 * 全局应用状态（骨架阶段只放最小内容）。
 * 后续登录态、当前小区、字典缓存统一放这里，不要散落在各组件。
 */
export const useAppStore = defineStore('app', () => {
  const token = ref(localStorage.getItem('pms_token') || '')
  const user = ref(null)

  function setToken(value) {
    token.value = value
    if (value) {
      localStorage.setItem('pms_token', value)
    } else {
      localStorage.removeItem('pms_token')
    }
  }

  function setUser(value) {
    user.value = value
  }

  function clear() {
    setToken('')
    setUser(null)
  }

  return { token, user, setToken, setUser, clear }
})

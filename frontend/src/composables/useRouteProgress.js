import { reactive } from 'vue'

/** 路由进度条状态（router.beforeEach 启动，afterEach/onError 完成） */
const state = reactive({ visible: false, percent: 0 })
let timer = null
let hideTimer = null

export function startRouteProgress() {
  if (hideTimer) {
    clearTimeout(hideTimer)
    hideTimer = null
  }
  if (timer) clearInterval(timer)
  state.visible = true
  state.percent = 8
  timer = setInterval(() => {
    state.percent = Math.min(88, state.percent + 7)
  }, 120)
}

export function doneRouteProgress() {
  if (timer) {
    clearInterval(timer)
    timer = null
  }
  if (!state.visible) return
  state.percent = 100
  hideTimer = setTimeout(() => {
    state.visible = false
    state.percent = 0
    hideTimer = null
  }, 240)
}

export function useRouteProgress() {
  return state
}

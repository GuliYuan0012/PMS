import { computed, reactive } from 'vue'

/** 全局请求 loading 计数（由 request.js 拦截器维护，GlobalLoadingBar 展示） */
const state = reactive({ pending: 0 })

export function beginRequest() {
  state.pending += 1
}

export function endRequest() {
  state.pending = Math.max(0, state.pending - 1)
}

export function useRequestLoading() {
  return {
    pending: computed(() => state.pending),
    isLoading: computed(() => state.pending > 0)
  }
}

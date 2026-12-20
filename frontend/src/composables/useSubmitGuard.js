import { ref } from 'vue'

/**
 * 表单防重复提交：提交期间 submitting=true，重复触发直接忽略。
 * 用法：
 *   const { submitting, run } = useSubmitGuard(async () => { await api() })
 *   <el-button :loading="submitting" @click="run">提交</el-button>
 */
export function useSubmitGuard(handler) {
  const submitting = ref(false)

  async function run(...args) {
    if (submitting.value) return undefined
    submitting.value = true
    try {
      return await handler(...args)
    } finally {
      submitting.value = false
    }
  }

  return { submitting, run }
}

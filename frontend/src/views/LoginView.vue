<script setup>
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useAuthStore } from '@/stores/auth'
import { useSubmitGuard } from '@/composables/useSubmitGuard'
import AppIcon from '@/components/AppIcon.vue'

const auth = useAuthStore()
const router = useRouter()
const route = useRoute()

const formRef = ref()
const form = reactive({ phone: '', password: '' })

const rules = {
  phone: [
    { required: true, message: '请填写手机号或学号', trigger: 'blur' },
    { pattern: /^\d{7,12}$/, message: '手机号或学号应为 7~12 位数字', trigger: 'blur' }
  ],
  password: [
    { required: true, message: '请填写密码', trigger: 'blur' },
    { min: 8, message: '密码至少需要 8 位', trigger: 'blur' }
  ]
}

// ---------- 失败锁定倒计时 ----------
const LOCK_STORAGE_KEY = 'pms_login_lock'
const lockedUntil = ref(0)
const lockPhone = ref('')
const now = ref(Date.now())
let lockTimer = null

const remainingSeconds = computed(() =>
  Math.max(0, Math.ceil((lockedUntil.value - now.value) / 1000)))
const locked = computed(() =>
  remainingSeconds.value > 0 && form.phone.trim() === lockPhone.value)
const lockText = computed(() => {
  const s = remainingSeconds.value
  return `${String(Math.floor(s / 60)).padStart(2, '0')}:${String(s % 60).padStart(2, '0')}`
})

function tickLock() {
  now.value = Date.now()
  if (lockedUntil.value <= now.value) {
    stopLockTimer()
    lockedUntil.value = 0
    lockPhone.value = ''
    localStorage.removeItem(LOCK_STORAGE_KEY)
  }
}
function stopLockTimer() {
  if (lockTimer) {
    clearInterval(lockTimer)
    lockTimer = null
  }
}
function startLockTimer(until, phone) {
  lockedUntil.value = until
  lockPhone.value = phone
  now.value = Date.now()
  localStorage.setItem(LOCK_STORAGE_KEY, JSON.stringify({ phone, until }))
  if (!lockTimer) lockTimer = setInterval(tickLock, 1000)
}
function restoreLock() {
  try {
    const saved = JSON.parse(localStorage.getItem(LOCK_STORAGE_KEY) || 'null')
    if (saved && saved.until > Date.now() && saved.phone) {
      form.phone = saved.phone
      startLockTimer(saved.until, saved.phone)
    } else {
      localStorage.removeItem(LOCK_STORAGE_KEY)
    }
  } catch {
    localStorage.removeItem(LOCK_STORAGE_KEY)
  }
}
function clearLock() {
  stopLockTimer()
  lockedUntil.value = 0
  lockPhone.value = ''
  localStorage.removeItem(LOCK_STORAGE_KEY)
}
/** 账号被锁定时后端消息形如「账号已锁定，请 10 分钟后再试」 */
function applyLockFromMessage(message) {
  const match = String(message || '').match(/(\d+)\s*分钟/)
  const minutes = Math.max(1, Number(match?.[1] || 10))
  startLockTimer(Date.now() + minutes * 60 * 1000, form.phone.trim())
}

const { submitting, run } = useSubmitGuard(async () => {
  try {
    await auth.login({ ...form })
    clearLock()
    ElMessage.success('登录成功')
    const redirect = route.query.redirect
    router.replace(typeof redirect === 'string' ? redirect : '/')
  } catch (err) {
    const code = err?.bizCode ?? err?.response?.data?.code
    const message = err?.bizMessage || err?.response?.data?.message || err?.message || ''
    if (Number(code) === 1003 && /锁定/.test(message)) {
      applyLockFromMessage(message)
    }
  }
})

async function submit() {
  if (locked.value) {
    ElMessage.warning(`账号已锁定，请 ${lockText.value} 后重试`)
    return
  }
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) return
  await run()
}

watch(() => form.phone, (value) => {
  // 切换到另一个手机号（非锁定账号）时自动解除提示
  if (value.trim() !== lockPhone.value && remainingSeconds.value > 0) {
    stopLockTimer()
    lockedUntil.value = 0
  }
})

onMounted(restoreLock)
onBeforeUnmount(stopLockTimer)
</script>

<template>
  <div class="auth-page">
    <div class="auth-shell">
      <div class="auth-brand">
        <span class="auth-brand__mark">P</span>
        <span>物业管理系统</span>
        <span class="auth-brand__tag">PMS</span>
      </div>

      <el-card class="auth-card" shadow="never">
        <h2 class="auth-title">欢迎回来</h2>
        <p class="auth-subtitle">登录后继续使用物业管理系统</p>

        <div v-if="locked" class="auth-lock" role="alert">
          <AppIcon name="lock" :size="18" />
          <div>
            <strong>账号已锁定</strong>
            <span>请于 <span class="auth-lock__time">{{ lockText }}</span> 后重试，或更换手机号登录</span>
          </div>
        </div>

        <el-form ref="formRef" :model="form" :rules="rules" label-position="top" @keyup.enter="submit">
          <el-form-item label="学号 / 手机号" prop="phone">
            <el-input v-model="form.phone" placeholder="7~12 位数字" maxlength="12" clearable />
          </el-form-item>
          <el-form-item label="密码" prop="password">
            <el-input v-model="form.password" type="password" show-password placeholder="至少 8 位，含字母和数字" />
          </el-form-item>
          <el-button
            type="primary"
            class="auth-submit"
            native-type="button"
            :loading="submitting"
            :disabled="submitting || locked"
            @click="submit"
          >
            {{ locked ? `已锁定 ${lockText}` : '登 录' }}
          </el-button>
        </el-form>

        <p class="auth-switch">
          没有账号？<router-link to="/register">立即注册</router-link>
        </p>
        <p class="auth-footnote">连续多次登录失败将临时锁定账号，请稍后再试</p>
      </el-card>
    </div>
  </div>
</template>

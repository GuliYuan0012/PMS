<script setup>
import { reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useAuthStore } from '@/stores/auth'
import { useSubmitGuard } from '@/composables/useSubmitGuard'

const auth = useAuthStore()
const router = useRouter()

const formRef = ref()
const form = reactive({
  phone: '',
  realName: '',
  password: '',
  confirmPassword: ''
})

function validateConfirm(rule, value, callback) {
  if (value !== form.password) {
    callback(new Error('两次输入的密码不一样，请检查后再试'))
  } else {
    callback()
  }
}

const rules = {
  phone: [
    { required: true, message: '请填写手机号或学号', trigger: 'blur' },
    { pattern: /^\d{7,12}$/, message: '手机号或学号应为 7~12 位数字', trigger: 'blur' }
  ],
  realName: [
    { required: true, message: '请填写昵称', trigger: 'blur' },
    { min: 2, max: 20, message: '昵称需要 2~20 个字', trigger: 'blur' }
  ],
  password: [
    { required: true, message: '请设置登录密码', trigger: 'blur' },
    { pattern: /^(?=.*[A-Za-z])(?=.*\d).{8,}$/, message: '密码至少 8 位，并且同时包含字母和数字', trigger: 'blur' }
  ],
  confirmPassword: [
    { required: true, message: '请再输入一次密码', trigger: 'blur' },
    { validator: validateConfirm, trigger: 'blur' }
  ]
}

const { submitting, run } = useSubmitGuard(async () => {
  try {
    await auth.register({
      phone: form.phone,
      realName: form.realName,
      password: form.password
    })
    ElMessage.success('注册成功，请登录')
    router.push('/login')
  } catch {
    // 错误提示由全局拦截器统一处理
  }
})

async function submit() {
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) return
  await run()
}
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
        <h2 class="auth-title">创建账号</h2>
        <p class="auth-subtitle">注册后自动成为住户角色</p>

        <el-form ref="formRef" :model="form" :rules="rules" label-position="top" @keyup.enter="submit">
          <el-form-item label="学号 / 手机号" prop="phone">
            <el-input v-model="form.phone" placeholder="7~12 位数字" maxlength="12" clearable />
          </el-form-item>
          <el-form-item label="昵称" prop="realName">
            <el-input v-model="form.realName" placeholder="2~20 个字" maxlength="20" clearable />
          </el-form-item>
          <el-form-item label="密码" prop="password">
            <el-input v-model="form.password" type="password" show-password placeholder="至少 8 位，含字母和数字" />
          </el-form-item>
          <el-form-item label="确认密码" prop="confirmPassword">
            <el-input v-model="form.confirmPassword" type="password" show-password placeholder="再次输入密码" />
          </el-form-item>
          <el-button
            type="primary"
            class="auth-submit"
            native-type="button"
            :loading="submitting"
            :disabled="submitting"
            @click="submit"
          >
            注 册
          </el-button>
        </el-form>

        <p class="auth-switch">
          已有账号？<router-link to="/login">去登录</router-link>
        </p>
      </el-card>
    </div>
  </div>
</template>

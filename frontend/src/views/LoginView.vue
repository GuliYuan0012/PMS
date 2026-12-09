<script setup>
import { reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const router = useRouter()
const route = useRoute()

const formRef = ref()
const loading = ref(false)

const form = reactive({ phone: '', password: '' })

const rules = {
  phone: [
    { required: true, message: '请输入学号/手机号', trigger: 'blur' },
    { pattern: /^\d{7,12}$/, message: '必须是 7~12 位数字', trigger: 'blur' }
  ],
  password: [
    { required: true, message: '请输入密码', trigger: 'blur' },
    { min: 8, message: '密码至少 8 位', trigger: 'blur' }
  ]
}

async function submit() {
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) return
  loading.value = true
  try {
    await auth.login({ ...form })
    ElMessage.success('登录成功')
    const redirect = route.query.redirect
    router.replace(typeof redirect === 'string' ? redirect : '/')
  } catch {
    // 错误提示由 axios 拦截器统一处理
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <div class="auth-page">
    <section class="hero">
      <div class="hero-badge">PMS · 物业管理</div>
      <h1>让社区服务<br />更简单、更透明</h1>
      <p>报修进度实时可见，账单在线缴纳，维修师傅评分透明可查。</p>
      <ul class="hero-points">
        <li>一键报修，进度全程可追踪</li>
        <li>账单在线缴纳，支持多种渠道</li>
        <li>卖家信用五维评分，服务有据可依</li>
      </ul>
    </section>

    <el-card class="auth-card" shadow="never">
      <h2 class="title">登录</h2>
      <p class="subtitle">物业管理系统</p>

      <el-form ref="formRef" :model="form" :rules="rules" label-position="top" @keyup.enter="submit">
        <el-form-item label="学号 / 手机号" prop="phone">
          <el-input v-model="form.phone" placeholder="7~12 位数字" maxlength="12" clearable size="large" />
        </el-form-item>
        <el-form-item label="密码" prop="password">
          <el-input v-model="form.password" type="password" show-password placeholder="至少 8 位，含字母和数字" size="large" />
        </el-form-item>
        <el-button type="primary" class="submit" :loading="loading" size="large" @click="submit">
          登 录
        </el-button>
      </el-form>

      <p class="switch">
        没有账号？<router-link to="/register">立即注册</router-link>
      </p>
    </el-card>
  </div>
</template>

<style scoped>
.auth-page {
  min-height: calc(100vh - 62px);
  display: grid;
  grid-template-columns: 1.1fr 420px;
  align-items: center;
  gap: 56px;
  max-width: 1120px;
  margin: 0 auto;
  padding: 40px 24px;
}
.hero-badge {
  display: inline-block;
  padding: 6px 14px;
  border-radius: 999px;
  font-size: 12px;
  font-weight: 600;
  letter-spacing: 1px;
  color: var(--pms-primary);
  background: #eaf0ff;
  margin-bottom: 20px;
}
.hero h1 {
  font-size: 40px;
  line-height: 1.25;
  margin: 0 0 16px;
  background: linear-gradient(120deg, var(--pms-primary), var(--pms-accent));
  -webkit-background-clip: text;
  background-clip: text;
  color: transparent;
}
.hero p {
  color: var(--pms-muted);
  font-size: 15px;
  line-height: 1.8;
  max-width: 460px;
}
.hero-points {
  margin: 24px 0 0;
  padding: 0;
  list-style: none;
  color: #374151;
  font-size: 14px;
}
.hero-points li {
  padding-left: 26px;
  position: relative;
  margin-bottom: 12px;
}
.hero-points li::before {
  content: "✓";
  position: absolute;
  left: 0;
  top: -1px;
  width: 18px;
  height: 18px;
  border-radius: 50%;
  font-size: 11px;
  line-height: 18px;
  text-align: center;
  color: #fff;
  background: linear-gradient(135deg, var(--pms-primary), var(--pms-accent));
}
.auth-card {
  padding: 12px 8px;
}
.title {
  margin: 0 0 4px;
  font-size: 26px;
  font-weight: 700;
}
.subtitle {
  margin: 0 0 24px;
  color: var(--pms-muted);
  font-size: 13px;
}
.submit {
  width: 100%;
  margin-top: 8px;
  height: 44px;
  font-size: 15px;
  font-weight: 600;
  background: linear-gradient(120deg, var(--pms-primary), var(--pms-accent));
  border: none;
  box-shadow: 0 8px 20px rgba(47, 107, 255, 0.32);
}
.switch {
  margin: 18px 0 0;
  text-align: center;
  font-size: 13px;
  color: var(--pms-muted);
}
.switch a {
  color: var(--pms-primary);
  text-decoration: none;
  font-weight: 600;
}
@media (max-width: 900px) {
  .auth-page { grid-template-columns: 1fr; gap: 24px; }
  .hero { text-align: center; }
  .hero p { margin: 0 auto; }
  .hero-points { display: inline-block; text-align: left; }
  .hero h1 { font-size: 30px; }
}
</style>
<script setup>
import { computed } from 'vue'
import { useAuthStore } from '@/stores/auth'
import MyCreditView from '@/views/MyCreditView.vue'

const auth = useAuthStore()

const roleLabel = computed(() => ({
  RESIDENT: '住户',
  STAFF: '物业员工',
  ADMIN: '系统管理员'
})[auth.role] || '')

const staffRoleLabel = computed(() => ({
  MANAGER: '物业经理',
  FINANCE: '收费员',
  WORKER: '维修工'
})[auth.user?.staffRole] || '')
</script>

<template>
  <div class="page">
    <div class="page-head">
      <h2 class="page-title">个人中心</h2>
      <p class="page-subtitle">账号信息与我的信用</p>
    </div>

    <el-card shadow="never">
      <template #header>账号信息</template>
      <el-descriptions :column="2" border>
        <el-descriptions-item label="姓名">{{ auth.user?.realName || '—' }}</el-descriptions-item>
        <el-descriptions-item label="手机号">{{ auth.user?.phone || '—' }}</el-descriptions-item>
        <el-descriptions-item label="角色">{{ roleLabel }}</el-descriptions-item>
        <el-descriptions-item label="岗位">
          {{ staffRoleLabel || '—' }}
        </el-descriptions-item>
      </el-descriptions>
    </el-card>

    <el-card shadow="never">
      <template #header>我的信用</template>
      <MyCreditView />
    </el-card>
  </div>
</template>

<style scoped>
.page { display: flex; flex-direction: column; gap: 16px; }
</style>

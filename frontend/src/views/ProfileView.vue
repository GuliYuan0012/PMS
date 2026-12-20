<script setup>
import { computed } from 'vue'
import { useAuthStore } from '@/stores/auth'
import { useBreakpoint } from '@/composables/useBreakpoint'
import MyCreditView from '@/views/MyCreditView.vue'

const auth = useAuthStore()
const { isMobile } = useBreakpoint()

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

const avatarText = computed(() => (auth.user?.realName || '用').slice(0, 1))
</script>

<template>
  <div class="page">
    <div class="page-head">
      <h2 class="page-title">个人中心</h2>
      <p class="page-subtitle">账号信息与我的信用</p>
    </div>

    <el-card shadow="never">
      <div class="profile-head">
        <div class="avatar" aria-hidden="true">{{ avatarText }}</div>
        <div class="profile-main">
          <div class="profile-name">{{ auth.user?.realName || '—' }}</div>
          <div class="profile-role">
            <el-tag size="small" type="info" effect="plain" round>{{ roleLabel }}</el-tag>
            <span v-if="staffRoleLabel">{{ staffRoleLabel }}</span>
            <span v-else>{{ auth.user?.phone || '' }}</span>
          </div>
        </div>
      </div>
      <el-descriptions :column="isMobile ? 1 : 2" border>
        <el-descriptions-item label="姓名">{{ auth.user?.realName || '—' }}</el-descriptions-item>
        <el-descriptions-item label="手机号">{{ auth.user?.phone || '—' }}</el-descriptions-item>
        <el-descriptions-item label="角色">{{ roleLabel }}</el-descriptions-item>
        <el-descriptions-item label="岗位">{{ staffRoleLabel || '—' }}</el-descriptions-item>
      </el-descriptions>
    </el-card>

    <el-card shadow="never">
      <template #header>我的信用</template>
      <MyCreditView />
    </el-card>
  </div>
</template>

<style scoped>
.page {
  display: flex;
  flex-direction: column;
  gap: var(--pms-spacing-16);
  width: 100%;
  max-width: 760px;
  margin: 0 auto;
}
.profile-head {
  display: flex;
  align-items: center;
  gap: var(--pms-spacing-12);
  margin-bottom: var(--pms-spacing-16);
}
.avatar {
  width: 52px;
  height: 52px;
  border-radius: 50%;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex: 0 0 auto;
  color: var(--pms-color-text-inverse);
  font-size: var(--pms-font-size-20);
  font-weight: var(--pms-font-weight-bold);
  background: linear-gradient(135deg, var(--pms-color-primary), var(--pms-color-secondary));
  box-shadow: 0 6px 16px rgba(47, 107, 255, 0.28);
}
.profile-main { min-width: 0; }
.profile-name {
  font-size: var(--pms-font-size-16);
  font-weight: var(--pms-font-weight-semibold);
  color: var(--pms-color-text);
  margin-bottom: var(--pms-spacing-4);
}
.profile-role {
  display: flex;
  align-items: center;
  gap: var(--pms-spacing-8);
  flex-wrap: wrap;
  color: var(--pms-color-text-muted);
  font-size: var(--pms-font-size-12);
}

@media (max-width: 767.98px) {
  .page { max-width: none; }
}
</style>

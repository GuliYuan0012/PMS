<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import { unreadNotificationCount } from '@/api/notification'
import MyCreditView from '@/views/MyCreditView.vue'
import ProfileQuickEntry from '@/components/ProfileQuickEntry.vue'

const auth = useAuthStore()
const router = useRouter()

const roleLabel = computed(() => ({
  RESIDENT: '住户',
  STAFF: '物业员工',
  ADMIN: '系统管理员'
})[auth.role] || '')

const roleTagType = computed(() => ({
  RESIDENT: 'success',
  STAFF: 'primary',
  ADMIN: 'warning'
})[auth.role] || 'info')

const staffRoleLabel = computed(() => ({
  MANAGER: '物业经理',
  FINANCE: '收费员',
  WORKER: '维修工'
})[auth.user?.staffRole] || '')

const avatarText = computed(() => (auth.user?.realName || '用').slice(0, 1))
const unreadCount = ref(0)

const quickEntries = computed(() => {
  const resident = auth.role === 'RESIDENT'
  return [
    {
      key: 'messages',
      title: '消息',
      description: '查看业务提醒与未读消息',
      icon: 'bell',
      path: '/messages',
      badge: unreadCount.value
    },
    {
      key: 'bills',
      title: '账单',
      description: resident ? '查看并缴纳物业费' : '查看费用与缴费流水',
      icon: 'receipt',
      path: resident ? '/my/bills' : '/admin/bills',
      badge: 0
    },
    {
      key: 'orders',
      title: '工单',
      description: resident ? '查看工单与报修进度' : '审核住户报修与派单',
      icon: 'wrench',
      path: resident ? '/orders' : '/admin/orders',
      badge: 0
    }
  ]
})

function go(entry) {
  router.push(entry.path)
}

onMounted(async () => {
  try {
    const r = await unreadNotificationCount()
    unreadCount.value = r?.count || 0
  } catch {
    unreadCount.value = 0
  }
})
</script>

<template>
  <div class="page profile-page">
    <div class="page-head">
      <h2 class="page-title">个人中心</h2>
      <p class="page-subtitle">账号信息、快捷入口与我的信用</p>
    </div>

    <!-- 头像 / 昵称 / 角色标签 信息卡 -->
    <el-card shadow="never" class="profile-card">
      <div class="profile-head">
        <div class="avatar" aria-hidden="true">{{ avatarText }}</div>
        <div class="profile-main">
          <div class="profile-name-row">
            <span class="profile-name">{{ auth.user?.realName || '—' }}</span>
            <el-tag size="small" :type="roleTagType" effect="plain" round>{{ roleLabel }}</el-tag>
          </div>
          <div class="profile-meta">
            <span>手机号 {{ auth.user?.phone || '—' }}</span>
            <span v-if="staffRoleLabel">岗位 {{ staffRoleLabel }}</span>
          </div>
        </div>
      </div>
    </el-card>

    <!-- 消息 / 账单 / 工单 快捷入口 -->
    <el-card shadow="never" class="quick-card">
      <template #header>
        <div class="section-head">
          <span>快捷入口</span>
          <span class="section-hint">消息 · 账单 · 工单</span>
        </div>
      </template>
      <div class="quick-grid">
        <ProfileQuickEntry
          v-for="entry in quickEntries"
          :key="entry.key"
          :title="entry.title"
          :description="entry.description"
          :icon="entry.icon"
          :badge="entry.badge"
          @click="go(entry)"
        />
      </div>
    </el-card>

    <!-- 信用信息卡 + 五维进度条 + 改进建议（仅本人数据） -->
    <MyCreditView />
  </div>
</template>

<style scoped>
.page {
  display: flex;
  flex-direction: column;
  gap: var(--pms-spacing-16);
  width: 100%;
  max-width: 820px;
  margin: 0 auto;
}
.profile-head {
  display: flex;
  align-items: center;
  gap: var(--pms-spacing-12);
}
.avatar {
  width: 56px;
  height: 56px;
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
.profile-main {
  min-width: 0;
  flex: 1;
}
.profile-name-row {
  display: flex;
  align-items: center;
  gap: var(--pms-spacing-8);
  flex-wrap: wrap;
}
.profile-name {
  font-size: var(--pms-font-size-16);
  font-weight: var(--pms-font-weight-semibold);
  color: var(--pms-color-text);
}
.profile-meta {
  display: flex;
  align-items: center;
  gap: var(--pms-spacing-8);
  flex-wrap: wrap;
  margin-top: var(--pms-spacing-4);
  color: var(--pms-color-text-muted);
  font-size: var(--pms-font-size-12);
}
.section-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: var(--pms-spacing-8);
  flex-wrap: wrap;
  font-size: var(--pms-font-size-16);
  font-weight: var(--pms-font-weight-semibold);
  color: var(--pms-color-text);
}
.section-hint {
  color: var(--pms-color-text-muted);
  font-size: var(--pms-font-size-12);
  font-weight: var(--pms-font-weight-regular);
}
.quick-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: var(--pms-spacing-12);
}

@media (max-width: 767.98px) {
  .page { max-width: none; }
  .quick-grid { grid-template-columns: 1fr; }
  .avatar { width: 48px; height: 48px; font-size: var(--pms-font-size-16); }
}
</style>

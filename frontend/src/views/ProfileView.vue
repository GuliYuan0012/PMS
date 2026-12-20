<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import { unreadNotificationCount } from '@/api/notification'
import { myHouses } from '@/api/visitor'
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

const avatarText = computed(() => (auth.user?.realName || '用').slice(0, 1))
const unreadCount = ref(0)
const houses = ref([])
const housesLoading = ref(false)

function houseLabel(house) {
  const building = house.building_no ? `${house.building_no}栋` : ''
  const unit = house.unit_no ? `${house.unit_no}单元` : ''
  const room = house.room_no || ''
  return `${building}${unit}${room}` || `房屋 #${house.id}`
}

const houseInfo = computed(() => {
  if (auth.role !== 'RESIDENT') return '暂未绑定房屋'
  if (housesLoading.value) return '房屋信息加载中'
  if (!houses.value.length) return '暂未绑定房屋'
  return houses.value.map(houseLabel).join('、')
})

const quickEntries = computed(() => {
  const messages = {
    key: 'messages',
    title: '消息通知',
    description: '查看业务提醒',
    icon: 'bell',
    path: '/messages',
    badge: unreadCount.value
  }
  if (auth.role === 'RESIDENT') {
    return [
      {
        key: 'repairs',
        title: '我的报修',
        description: '查看报修进度',
        icon: 'wrench',
        path: '/my/repairs',
        badge: 0
      },
      {
        key: 'bills',
        title: '我的账单',
        description: '查看并缴纳账单',
        icon: 'receipt',
        path: '/my/bills',
        badge: 0
      },
      messages
    ]
  }
  return [
    {
      key: 'orders',
      title: '工单管理',
      description: '处理住户报修与派单',
      icon: 'wrench',
      path: '/admin/orders',
      badge: 0
    },
    {
      key: 'bills',
      title: '费用管理',
      description: '查看费用与缴费流水',
      icon: 'receipt',
      path: '/admin/bills',
      badge: 0
    },
    messages
  ]
})

function go(entry) {
  router.push(entry.path)
}

async function loadHouses() {
  if (auth.role !== 'RESIDENT') return
  housesLoading.value = true
  try {
    const data = await myHouses()
    houses.value = Array.isArray(data) ? data : []
  } catch {
    houses.value = []
  } finally {
    housesLoading.value = false
  }
}

async function loadUnread() {
  try {
    const r = await unreadNotificationCount()
    unreadCount.value = r?.count || 0
  } catch {
    unreadCount.value = 0
  }
}

function handleLogout() {
  auth.logout()
  router.replace('/login')
}

onMounted(async () => {
  await Promise.allSettled([loadHouses(), loadUnread()])
})
</script>

<template>
  <div class="page profile-page">
    <div class="page-head">
      <h2 class="page-title">个人中心</h2>
      <p class="page-subtitle">账号信息、常用入口与信用等级</p>
    </div>

    <!-- 顶部仅保留：头像 / 姓名 / 房屋信息 / 角色标签 -->
    <el-card shadow="never" class="profile-card">
      <div class="profile-head">
        <div class="avatar" aria-hidden="true">{{ avatarText }}</div>
        <div class="profile-main">
          <div class="profile-name-row">
            <span class="profile-name">{{ auth.user?.realName || '—' }}</span>
            <el-tag size="small" :type="roleTagType" effect="plain" round>{{ roleLabel }}</el-tag>
          </div>
          <div v-if="houseInfo" class="profile-house">{{ houseInfo }}</div>
        </div>
      </div>
    </el-card>

    <!-- 仅保留三个入口：我的报修 / 我的账单 / 消息通知 -->
    <el-card shadow="never" class="quick-card">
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

    <!-- 信用只展示等级徽章 + 一句话建议 -->
    <MyCreditView />

    <!-- 退出登录固定放最底部 -->
    <div class="logout-wrap">
      <el-button class="logout-button" type="danger" plain @click="handleLogout">退出登录</el-button>
    </div>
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
.profile-house {
  margin-top: var(--pms-spacing-4);
  color: var(--pms-color-text-secondary);
  font-size: var(--pms-font-size-14);
  line-height: 1.5;
  word-break: break-word;
}
.quick-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: var(--pms-spacing-12);
}
.logout-wrap {
  margin-top: var(--pms-spacing-8);
  padding-bottom: var(--pms-spacing-8);
}
.logout-button {
  width: 100%;
  height: 44px;
}

@media (max-width: 767.98px) {
  .page { max-width: none; }
  .quick-grid { grid-template-columns: 1fr; }
  .avatar { width: 48px; height: 48px; font-size: var(--pms-font-size-16); }
}
</style>

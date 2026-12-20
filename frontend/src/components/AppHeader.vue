<script setup>
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import { useBreakpoint } from '@/composables/useBreakpoint'
import request from '@/api/request'
import AppIcon from '@/components/AppIcon.vue'

defineProps({
  showMenuButton: { type: Boolean, default: false }
})
defineEmits(['toggle-menu'])

const PROJECT_KEY = 'pms_admin_project_id'

const auth = useAuthStore()
const router = useRouter()
const route = useRoute()
const { isMobile, isXs } = useBreakpoint()

const roleLabel = computed(() => ({
  RESIDENT: '住户',
  STAFF: '物业员工',
  ADMIN: '系统管理员'
})[auth.role] || '')

const isAdminSide = computed(() => ['STAFF', 'ADMIN'].includes(auth.role))
const avatarText = computed(() => (auth.user?.realName || '用').slice(0, 1))

// 顶部栏：小区切换 / 消息 / 用户菜单
const projects = ref([])
const projectId = ref(localStorage.getItem(PROJECT_KEY) || '')
const projectOptions = computed(() => [
  { value: '', label: '全部小区' },
  ...projects.value.map((p) => ({ value: String(p.id), label: p.name }))
])
const unreadCount = ref(0)

async function loadProjects() {
  if (!isAdminSide.value) {
    projects.value = []
    return
  }
  try {
    // 管理端项目切换使用房产结构树的项目列表（STAFF/ADMIN 均有 house:read）
    const tree = await request.get('/admin/properties/tree', {
      silentError: true,
      skipProjectScope: true
    })
    projects.value = (tree || []).map((p) => ({
      id: p.projectId,
      name: p.projectName || '小区'
    }))
    if (projectId.value && !projects.value.some((p) => String(p.id) === String(projectId.value))) {
      projectId.value = ''
      localStorage.removeItem(PROJECT_KEY)
    }
  } catch {
    projects.value = []
  }
}

function onUnreadChanged(event) {
  const value = Number(event?.detail)
  if (Number.isFinite(value)) unreadCount.value = value
}

async function loadUnread() {
  if (!auth.isLoggedIn) {
    unreadCount.value = 0
    return
  }
  try {
    const data = await request.get('/notifications/unread-count', { silentError: true })
    unreadCount.value = data?.count || 0
  } catch {
    unreadCount.value = 0
  }
}

function onProjectChange(value) {
  projectId.value = value || ''
  if (projectId.value) localStorage.setItem(PROJECT_KEY, String(projectId.value))
  else localStorage.removeItem(PROJECT_KEY)
  // 切换小区后刷新当前页，让支持 projectId 的列表/看板按新小区重新加载
  window.location.reload()
}

function handleUserCommand(command) {
  if (command === 'workbench') {
    router.push('/workbench')
  } else if (command === 'profile') {
    router.push('/me/profile')
  } else if (command === 'logout') {
    handleLogout()
  }
}

function handleLogout() {
  auth.logout()
  router.push('/login')
}

watch(
  () => auth.isLoggedIn,
  (loggedIn) => {
    if (loggedIn) {
      loadProjects()
      loadUnread()
    } else {
      projects.value = []
      unreadCount.value = 0
    }
  },
  { immediate: true }
)

watch(
  () => route.fullPath,
  () => {
    if (auth.isLoggedIn) loadUnread()
  }
)
onMounted(() => window.addEventListener('pms:unread-changed', onUnreadChanged))
onBeforeUnmount(() => window.removeEventListener('pms:unread-changed', onUnreadChanged))
</script>

<template>
  <header class="app-header">
    <div class="header-left">
      <button
        v-if="showMenuButton"
        class="menu-button"
        type="button"
        aria-label="打开导航菜单"
        @click="$emit('toggle-menu')"
      >
        <AppIcon name="menu" :size="20" />
      </button>
      <div class="brand" @click="router.push('/')">
        <span class="brand-text">物业管理系统</span>
        <span v-if="!isXs" class="app-tag">PMS</span>
      </div>
    </div>

    <div class="right">
      <template v-if="auth.isLoggedIn">
        <el-select
          v-if="isAdminSide"
          v-model="projectId"
          class="project-switch"
          placeholder="小区切换"
          aria-label="小区切换"
          @change="onProjectChange"
        >
          <el-option
            v-for="opt in projectOptions"
            :key="opt.value"
            :label="opt.label"
            :value="opt.value"
          />
        </el-select>

        <el-badge :value="unreadCount" :max="99" :hidden="unreadCount === 0" class="msg-badge">
          <button
            type="button"
            class="icon-button"
            aria-label="消息"
            title="消息"
            @click="router.push('/messages')"
          >
            <AppIcon name="bell" :size="20" />
          </button>
        </el-badge>

        <el-dropdown trigger="click" @command="handleUserCommand">
          <button type="button" class="user-trigger" aria-label="用户菜单">
            <span class="user-avatar" aria-hidden="true">{{ avatarText }}</span>
            <span v-if="!isMobile" class="user-name">{{ auth.user?.realName || '用户' }}</span>
            <AppIcon name="chevron-down" :size="14" />
          </button>
          <template #dropdown>
            <el-dropdown-menu>
              <el-dropdown-item disabled>{{ roleLabel }} · {{ auth.user?.realName || '' }}</el-dropdown-item>
              <el-dropdown-item v-if="isAdminSide" command="workbench">工作台</el-dropdown-item>
              <el-dropdown-item command="profile">个人中心</el-dropdown-item>
              <el-dropdown-item divided command="logout">退出登录</el-dropdown-item>
            </el-dropdown-menu>
          </template>
        </el-dropdown>
      </template>
      <template v-else>
        <el-button link type="primary" @click="router.push('/login')">登录</el-button>
        <el-button link @click="router.push('/register')">注册</el-button>
      </template>
    </div>
  </header>
</template>

<style scoped>
.app-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--pms-spacing-16);
  padding: 0 var(--pms-spacing-24);
  height: var(--pms-header-height);
  background: rgba(255, 255, 255, 0.86);
  backdrop-filter: saturate(180%) blur(12px);
  border-bottom: 1px solid var(--pms-color-border);
  position: sticky;
  top: 0;
  z-index: 100;
}
.header-left {
  display: flex;
  align-items: center;
  gap: var(--pms-spacing-8);
  min-width: 0;
}
.menu-button {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 36px;
  height: 36px;
  padding: 0;
  border-radius: var(--pms-radius-md);
  border: 1px solid var(--pms-color-border);
  background: var(--pms-color-surface);
  color: var(--pms-color-text-secondary);
  cursor: pointer;
  transition: background-color var(--pms-transition-fast), color var(--pms-transition-fast);
}
.menu-button:hover {
  background: var(--pms-color-surface-hover);
  color: var(--pms-color-primary);
}
.brand {
  font-size: var(--pms-font-size-16);
  font-weight: var(--pms-font-weight-bold);
  cursor: pointer;
  display: flex;
  align-items: center;
  gap: var(--pms-spacing-8);
  white-space: nowrap;
  letter-spacing: 0.02em;
}
.brand::before {
  content: "P";
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 30px;
  height: 30px;
  border-radius: var(--pms-radius-md);
  color: var(--pms-color-text-inverse);
  font-size: var(--pms-font-size-16);
  font-weight: 800;
  background: linear-gradient(135deg, var(--pms-color-primary), var(--pms-color-secondary));
  box-shadow: 0 4px 12px rgba(47, 107, 255, 0.35);
  flex: 0 0 auto;
}
.app-tag {
  padding: 2px 8px;
  font-size: var(--pms-font-size-12);
  font-weight: var(--pms-font-weight-semibold);
  color: var(--pms-color-primary);
  background: var(--pms-color-primary-soft);
  border-radius: var(--pms-radius-pill);
  letter-spacing: 0.08em;
}
.right {
  display: flex;
  align-items: center;
  gap: var(--pms-spacing-8);
  white-space: nowrap;
  min-width: 0;
}
.project-switch {
  width: 160px;
}
.project-switch :deep(.el-select__wrapper) {
  border-radius: var(--pms-radius-pill);
  min-height: 34px;
  font-size: var(--pms-font-size-14);
}
.icon-button {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 36px;
  height: 36px;
  padding: 0;
  border: 1px solid var(--pms-color-border);
  border-radius: 50%;
  background: var(--pms-color-surface);
  color: var(--pms-color-text-secondary);
  cursor: pointer;
  transition: background-color var(--pms-transition-fast), color var(--pms-transition-fast);
}
.icon-button:hover {
  background: var(--pms-color-surface-hover);
  color: var(--pms-color-primary);
}
.msg-badge {
  line-height: 1;
}
.user-trigger {
  display: inline-flex;
  align-items: center;
  gap: var(--pms-spacing-8);
  padding: 3px 8px 3px 3px;
  border: 1px solid var(--pms-color-border);
  border-radius: var(--pms-radius-pill);
  background: var(--pms-color-surface);
  color: var(--pms-color-text-secondary);
  cursor: pointer;
  font-size: var(--pms-font-size-14);
  max-width: 180px;
}
.user-trigger:hover {
  background: var(--pms-color-surface-hover);
}
.user-avatar {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 28px;
  height: 28px;
  flex: 0 0 auto;
  border-radius: 50%;
  color: var(--pms-color-text-inverse);
  font-size: var(--pms-font-size-12);
  font-weight: var(--pms-font-weight-semibold);
  background: linear-gradient(135deg, var(--pms-color-primary), var(--pms-color-secondary));
}
.user-name {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

@media (max-width: 767.98px) {
  .app-header { padding: 0 var(--pms-spacing-12); gap: var(--pms-spacing-8); }
  .menu-button { width: 40px; height: 40px; }
  .brand { min-height: 44px; font-size: var(--pms-font-size-14); gap: var(--pms-spacing-4); }
  .brand::before { width: 26px; height: 26px; border-radius: var(--pms-radius-sm); }
  .project-switch { width: 96px; }
  .project-switch :deep(.el-select__wrapper) { min-height: 32px; font-size: var(--pms-font-size-12); }
  .right { gap: var(--pms-spacing-4); }
  .icon-button { width: 32px; height: 32px; }
  .user-trigger { padding: 3px; }
  .user-trigger :deep(.app-icon) { display: none; }
}
</style>

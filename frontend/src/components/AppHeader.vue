<script setup>
import { computed } from 'vue'
import { useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import { useBreakpoint } from '@/composables/useBreakpoint'
import AppIcon from '@/components/AppIcon.vue'

defineProps({
  showMenuButton: { type: Boolean, default: false }
})
defineEmits(['toggle-menu'])

const auth = useAuthStore()
const router = useRouter()
const { isMobile, isXs } = useBreakpoint()

const roleLabel = computed(() => ({
  RESIDENT: '住户',
  STAFF: '物业员工',
  ADMIN: '系统管理员'
})[auth.role] || '')

function handleLogout() {
  auth.logout()
  router.push('/login')
}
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
        <el-tag v-if="!isMobile" type="info" effect="plain" round>{{ roleLabel }}</el-tag>
        <span v-if="!isMobile" class="user">{{ auth.user?.realName }}</span>
        <el-button link type="primary" @click="handleLogout">退出</el-button>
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
}
.user {
  color: var(--pms-color-text-muted);
  font-size: var(--pms-font-size-14);
}

@media (max-width: 767.98px) {
  .app-header { padding: 0 var(--pms-spacing-12); gap: var(--pms-spacing-8); }
  .menu-button { width: 44px; height: 44px; }
  .brand { min-height: 44px; }
  .brand { font-size: var(--pms-font-size-14); gap: var(--pms-spacing-4); }
  .brand::before { width: 26px; height: 26px; border-radius: var(--pms-radius-sm); }
}
</style>

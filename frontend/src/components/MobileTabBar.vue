<script setup>
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import AppIcon from '@/components/AppIcon.vue'

/** 住户移动端底部 tab：首页 / 报修 / 账单 / 我的（消息统一放首页/个人中心入口） */
const router = useRouter()
const route = useRoute()

const tabs = [
  { path: '/home', label: '首页', icon: 'home' },
  { path: '/my/repairs', label: '报修', icon: 'wrench' },
  { path: '/my/bills', label: '账单', icon: 'receipt' },
  { path: '/me/profile', label: '我的', icon: 'user' }
]

const activePath = computed(() => {
  const path = route.path
  if (path === '/home' || path.startsWith('/notices')) return '/home'
  if (path.startsWith('/my/repairs') || path.startsWith('/orders')) return '/my/repairs'
  if (path.startsWith('/my/bills') || path.startsWith('/invoices')) return '/my/bills'
  if (path.startsWith('/me/profile') || path.startsWith('/messages')) return '/me/profile'
  if (path.startsWith('/visitors')) return '/me/profile'
  return path
})
</script>

<template>
  <nav class="mobile-tabbar" aria-label="底部导航">
    <button
      v-for="tab in tabs"
      :key="tab.path"
      type="button"
      class="tab-item"
      :class="{ 'is-active': activePath === tab.path }"
      :aria-current="activePath === tab.path ? 'page' : undefined"
      @click="router.push(tab.path)"
    >
      <AppIcon :name="tab.icon" :size="20" />
      <span class="tab-label">{{ tab.label }}</span>
    </button>
  </nav>
</template>

<style scoped>
.mobile-tabbar {
  position: fixed;
  left: 0;
  right: 0;
  bottom: 0;
  z-index: 95;
  display: flex;
  align-items: stretch;
  height: calc(58px + env(safe-area-inset-bottom));
  padding-bottom: env(safe-area-inset-bottom);
  background: rgba(255, 255, 255, 0.94);
  backdrop-filter: saturate(180%) blur(12px);
  border-top: 1px solid var(--pms-color-border);
  box-shadow: 0 -4px 18px rgba(31, 45, 80, 0.06);
  box-sizing: border-box;
}
.tab-item {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 3px;
  border: 0;
  background: transparent;
  color: var(--pms-color-text-muted);
  font-size: var(--pms-font-size-12);
  line-height: 1.2;
  cursor: pointer;
  transition: color var(--pms-transition-fast);
  -webkit-tap-highlight-color: transparent;
  min-width: 0;
}
.tab-item.is-active {
  color: var(--pms-color-primary);
  font-weight: var(--pms-font-weight-semibold);
}
.tab-label {
  font-size: var(--pms-font-size-12);
}
</style>

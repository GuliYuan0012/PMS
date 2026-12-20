<script setup>
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import AppIcon from '@/components/AppIcon.vue'
import { menuGroupsForRole } from '@/config/adminMenu'

const props = defineProps({
  /** 768~991 图标栏（折叠为图标） */
  collapsed: { type: Boolean, default: false },
  /** <768 抽屉内展示：始终展开、不吸顶 */
  inDrawer: { type: Boolean, default: false }
})
const emit = defineEmits(['navigate'])

const auth = useAuthStore()
const router = useRouter()
const route = useRoute()

/** 左侧导航按角色渲染：住户 / 物业员工 / 系统管理员（每项带内联 SVG 图标） */
// 住户沿用原有扁平菜单；员工/超管使用 4 组分组菜单（配置见 config/adminMenu.js）
const residentMenus = computed(() => {
  if (auth.role !== 'RESIDENT') return []
  return [
    { index: '/me/profile', label: '个人中心', icon: 'user' },
    { index: '/home', label: '首页', icon: 'home' },
    { index: '/my/bills', label: '我的账单', icon: 'receipt' },
    { index: '/my/repairs', label: '我的报修', icon: 'wrench' },
    { index: '/orders', label: '工单列表', icon: 'wrench' },
    { index: '/visitors', label: '访客预约', icon: 'users' },
    { index: '/invoices', label: '我的发票', icon: 'file' },
    { index: '/notices', label: '公告通知', icon: 'megaphone' },
    { index: '/messages', label: '消息中心', icon: 'bell' }
  ]
})

const adminGroups = computed(() => menuGroupsForRole(auth.role))
const hasMenus = computed(() => residentMenus.value.length > 0 || adminGroups.value.length > 0)
const defaultOpenGroups = computed(() => {
  const keys = []
  for (const group of adminGroups.value) {
    if (group.defaultOpen) keys.push(group.key)
    for (const sub of group.subGroups || []) {
      if (sub.defaultOpen) keys.push(sub.key)
    }
  }
  return keys
})

// 账单出账/缴费流水共用 /admin/bills，用 query 区分高亮；其他路由使用 path
const activeMenu = computed(() => {
  if (route.path === '/admin/bills') {
    if (route.query.action === 'generate') return '/admin/bills?action=generate'
    if (route.query.view === 'payments') return '/admin/bills?view=payments'
    return '/admin/bills'
  }
  return route.path
})

const isCollapsed = computed(() => props.collapsed && !props.inDrawer)

function onSelect(index) {
  router.push(index)
  emit('navigate')
}
</script>

<template>
  <aside class="app-sidebar" :class="{ 'is-collapsed': isCollapsed, 'is-drawer': inDrawer }">
    <el-menu
      v-if="hasMenus"
      :default-active="activeMenu"
      :default-openeds="defaultOpenGroups"
      :collapse="isCollapsed"
      :collapse-transition="false"
      class="side-menu"
      @select="onSelect"
    >
      <!-- 住户：保持原扁平菜单 -->
      <template v-if="auth.role === 'RESIDENT'">
        <el-menu-item v-for="m in residentMenus" :key="m.index" :index="m.index">
          <AppIcon :name="m.icon" :size="18" />
          <template #title>{{ m.label }}</template>
        </el-menu-item>
      </template>

      <!-- 员工/超管：四组分组菜单；员工只可见日常运营，超管可见全部 -->
      <template v-else>
        <el-sub-menu v-for="group in adminGroups" :key="group.key" :index="group.key">
          <template #title>
            <AppIcon :name="group.icon" :size="18" />
            <span>{{ group.title }}</span>
          </template>
          <el-menu-item v-for="m in group.items || []" :key="m.key" :index="m.path">
            <AppIcon :name="m.icon" :size="18" />
            <template #title>{{ m.label }}</template>
          </el-menu-item>
          <el-sub-menu
            v-for="sub in group.subGroups || []"
            :key="sub.key"
            :index="sub.key"
          >
            <template #title>
              <AppIcon :name="sub.icon || 'gear'" :size="16" />
              <span>{{ sub.title }}</span>
            </template>
            <el-menu-item v-for="m in sub.items || []" :key="m.key" :index="m.path">
              <AppIcon :name="m.icon" :size="16" />
              <template #title>{{ m.label }}</template>
            </el-menu-item>
          </el-sub-menu>
        </el-sub-menu>
      </template>
    </el-menu>
  </aside>
</template>

<style scoped>
.app-sidebar {
  width: var(--pms-sidebar-width);
  flex: 0 0 var(--pms-sidebar-width);
  padding: var(--pms-spacing-16) var(--pms-spacing-12);
  border-right: 1px solid var(--pms-color-border);
  background: rgba(255, 255, 255, 0.7);
  backdrop-filter: blur(8px);
  position: sticky;
  top: var(--pms-header-height);
  align-self: flex-start;
  height: calc(100vh - var(--pms-header-height));
  overflow-y: auto;
  transition: width var(--pms-transition-base), flex-basis var(--pms-transition-base);
}
.app-sidebar.is-collapsed {
  width: var(--pms-sidebar-rail-width);
  flex: 0 0 var(--pms-sidebar-rail-width);
  padding: var(--pms-spacing-16) var(--pms-spacing-8);
}
.app-sidebar.is-drawer {
  position: static;
  width: 100%;
  flex: 1 1 auto;
  height: 100%;
  border-right: none;
  background: var(--pms-color-surface);
  backdrop-filter: none;
}
.side-menu {
  border-right: none !important;
  background: transparent;
  width: 100%;
}
.side-menu :deep(.el-menu-item) {
  height: 44px;
  line-height: 44px;
  border-radius: var(--pms-radius-md);
  margin-bottom: var(--pms-spacing-4);
  font-size: var(--pms-font-size-14);
  display: flex;
  align-items: center;
  gap: var(--pms-spacing-8);
  padding: 0 var(--pms-spacing-12) !important;
}
.side-menu :deep(.el-menu-item .app-icon) {
  flex: 0 0 auto;
}
.side-menu :deep(.el-sub-menu__title) {
  height: 44px;
  line-height: 44px;
  border-radius: var(--pms-radius-md);
  padding: 0 var(--pms-spacing-12) !important;
  font-size: var(--pms-font-size-14);
  font-weight: var(--pms-font-weight-semibold);
  color: var(--pms-color-text-secondary);
}
.side-menu :deep(.el-sub-menu .el-menu-item) {
  padding-left: 40px !important;
}
.side-menu :deep(.el-sub-menu .el-sub-menu__title) {
  padding-left: 40px !important;
  height: 38px;
  line-height: 38px;
  font-size: var(--pms-font-size-13, 13px);
  font-weight: var(--pms-font-weight-medium);
  color: var(--pms-color-text-secondary);
}
.side-menu :deep(.el-sub-menu .el-sub-menu .el-menu-item) {
  padding-left: 56px !important;
  height: 38px;
  line-height: 38px;
  font-size: var(--pms-font-size-13, 13px);
}
.side-menu :deep(.el-menu-item.is-active) {
  color: var(--pms-color-primary);
  background: var(--pms-color-primary-soft);
  font-weight: var(--pms-font-weight-semibold);
}
.side-menu :deep(.el-menu-item:hover) {
  background: var(--pms-color-surface-hover);
}

/* 折叠图标栏 */
.app-sidebar.is-collapsed .side-menu.el-menu--collapse {
  width: 100%;
}
.app-sidebar.is-collapsed .side-menu :deep(.el-menu-item) {
  justify-content: center;
  padding: 0 !important;
}
.app-sidebar.is-collapsed .side-menu :deep(.el-menu-item .app-icon) {
  margin: 0;
}
</style>

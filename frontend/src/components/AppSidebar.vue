<script setup>
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import AppIcon from '@/components/AppIcon.vue'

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
const menus = computed(() => {
  if (auth.role === 'RESIDENT') {
    return [
      { index: '/orders', label: '工单列表', icon: 'wrench' },
      { index: '/notices', label: '公告通知', icon: 'megaphone' },
      { index: '/visitors', label: '访客预约', icon: 'users' },
      { index: '/my/bills', label: '我的账单', icon: 'receipt' },
      { index: '/my/repairs', label: '我的报修', icon: 'wrench' },
      { index: '/invoices', label: '我的发票', icon: 'file' },
      { index: '/messages', label: '消息中心', icon: 'bell' },
      { index: '/me/profile', label: '个人中心', icon: 'user' },
      { index: '/design-system', label: '设计规范', icon: 'palette' }
    ]
  }
  if (auth.role === 'STAFF') {
    return [
      { index: '/admin/dashboard', label: '经营看板', icon: 'chart' },
      { index: '/admin/orders', label: '工单管理', icon: 'wrench' },
      { index: '/admin/notices', label: '公告管理', icon: 'megaphone' },
      { index: '/admin/visitors', label: '访客管理', icon: 'users' },
      { index: '/admin/devices', label: '设备管理', icon: 'cpu' },
      { index: '/admin/inspections', label: '巡检管理', icon: 'clipboard' },
      { index: '/admin/leases', label: '租赁合同', icon: 'file' },
      { index: '/admin/keys', label: '钥匙管理', icon: 'key' },
      { index: '/admin/renovations', label: '装修备案', icon: 'hammer' },
      { index: '/admin/bills', label: '费用管理', icon: 'receipt' },
      { index: '/admin/invoices', label: '发票管理', icon: 'file' },
      { index: '/admin/finance-report', label: '财务报表', icon: 'wallet' },
      { index: '/messages', label: '消息中心', icon: 'bell' },
      { index: '/me/profile', label: '个人中心', icon: 'user' },
      { index: '/design-system', label: '设计规范', icon: 'palette' }
    ]
  }
  if (auth.role === 'ADMIN') {
    return [
      { index: '/admin/dashboard', label: '经营看板', icon: 'chart' },
      { index: '/admin/orders', label: '工单管理', icon: 'wrench' },
      { index: '/admin/notices', label: '公告管理', icon: 'megaphone' },
      { index: '/admin/visitors', label: '访客管理', icon: 'users' },
      { index: '/admin/devices', label: '设备管理', icon: 'cpu' },
      { index: '/admin/inspections', label: '巡检管理', icon: 'clipboard' },
      { index: '/admin/leases', label: '租赁合同', icon: 'file' },
      { index: '/admin/keys', label: '钥匙管理', icon: 'key' },
      { index: '/admin/renovations', label: '装修备案', icon: 'hammer' },
      { index: '/admin/projects', label: '小区管理', icon: 'building' },
      { index: '/admin/properties', label: '房产结构', icon: 'layers' },
      { index: '/admin/users', label: '用户管理', icon: 'users' },
      { index: '/admin/overview', label: '房屋总览', icon: 'home' },
      { index: '/admin/houses', label: '基础数据', icon: 'home' },
      { index: '/admin/permissions', label: '权限配置', icon: 'shield' },
      { index: '/admin/configs', label: '系统配置', icon: 'gear' },
      { index: '/admin/jobs', label: '定时任务', icon: 'clock' },
      { index: '/admin/login-logs', label: '登录日志', icon: 'list' },
      { index: '/admin/consistency-check', label: '一致性校验', icon: 'shield' },
      { index: '/admin/invoices', label: '发票管理', icon: 'file' },
      { index: '/admin/ranking-config', label: '排名配置', icon: 'trophy' },
      { index: '/admin/finance-report', label: '财务报表', icon: 'wallet' },
      { index: '/messages', label: '消息中心', icon: 'bell' },
      { index: '/me/profile', label: '个人中心', icon: 'user' },
      { index: '/design-system', label: '设计规范', icon: 'palette' }
    ]
  }
  return []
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
      v-if="menus.length"
      :default-active="route.path"
      :collapse="isCollapsed"
      :collapse-transition="false"
      class="side-menu"
      @select="onSelect"
    >
      <el-menu-item v-for="m in menus" :key="m.index" :index="m.index">
        <AppIcon :name="m.icon" :size="18" />
        <template #title>{{ m.label }}</template>
      </el-menu-item>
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

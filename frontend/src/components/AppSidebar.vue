<script setup>
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const router = useRouter()
const route = useRoute()

/** 左侧导航按角色渲染：住户 / 物业员工 / 系统管理员 */
const menus = computed(() => {
  if (auth.role === 'RESIDENT') {
    return [
      { index: '/orders', label: '工单列表' },
      { index: '/notices', label: '公告通知' },
      { index: '/visitors', label: '访客预约' },
      { index: '/my/bills', label: '我的账单' },
      { index: '/my/repairs', label: '我的报修' },
      { index: '/invoices', label: '我的发票' },
      { index: '/messages', label: '消息中心' },
      { index: '/me/profile', label: '个人中心' }
    ]
  }
  if (auth.role === 'STAFF') {
    return [
      { index: '/admin/dashboard', label: '经营看板' },
      { index: '/admin/orders', label: '工单管理' },
      { index: '/admin/notices', label: '公告管理' },
      { index: '/admin/visitors', label: '访客管理' },
      { index: '/admin/devices', label: '设备管理' },
      { index: '/admin/inspections', label: '巡检管理' },
      { index: '/admin/leases', label: '租赁合同' },
      { index: '/admin/keys', label: '钥匙管理' },
      { index: '/admin/renovations', label: '装修备案' },
      { index: '/admin/bills', label: '费用管理' },
      { index: '/admin/invoices', label: '发票管理' },
      { index: '/admin/finance-report', label: '财务报表' },
      { index: '/messages', label: '消息中心' },
      { index: '/me/profile', label: '个人中心' }
    ]
  }
  if (auth.role === 'ADMIN') {
    return [
      { index: '/admin/dashboard', label: '经营看板' },
      { index: '/admin/orders', label: '工单管理' },
      { index: '/admin/notices', label: '公告管理' },
      { index: '/admin/visitors', label: '访客管理' },
      { index: '/admin/devices', label: '设备管理' },
      { index: '/admin/inspections', label: '巡检管理' },
      { index: '/admin/leases', label: '租赁合同' },
      { index: '/admin/keys', label: '钥匙管理' },
      { index: '/admin/renovations', label: '装修备案' },
      { index: '/admin/projects', label: '小区管理' },
      { index: '/admin/properties', label: '房产结构' },
      { index: '/admin/users', label: '用户管理' },
      { index: '/admin/overview', label: '房屋总览' },
      { index: '/admin/houses', label: '基础数据' },
      { index: '/admin/permissions', label: '权限配置' },
      { index: '/admin/configs', label: '系统配置' },
      { index: '/admin/jobs', label: '定时任务' },
      { index: '/admin/login-logs', label: '登录日志' },
      { index: '/admin/invoices', label: '发票管理' },
      { index: '/admin/ranking-config', label: '排名配置' },
      { index: '/admin/finance-report', label: '财务报表' },
      { index: '/messages', label: '消息中心' },
      { index: '/me/profile', label: '个人中心' }
    ]
  }
  return []
})

function onSelect(index) {
  router.push(index)
}
</script>

<template>
  <aside class="app-sidebar">
    <el-menu
      v-if="menus.length"
      :default-active="route.path"
      class="side-menu"
      @select="onSelect"
    >
      <el-menu-item v-for="m in menus" :key="m.index" :index="m.index">
        {{ m.label }}
      </el-menu-item>
    </el-menu>
  </aside>
</template>

<style scoped>
.app-sidebar {
  width: 200px;
  flex: 0 0 200px;
  padding: 16px 10px;
  border-right: 1px solid var(--pms-border);
  background: rgba(255, 255, 255, 0.7);
  backdrop-filter: blur(8px);
  position: sticky;
  top: 62px;
  align-self: flex-start;
  height: calc(100vh - 62px);
  overflow-y: auto;
}
.side-menu {
  border-right: none !important;
  background: transparent;
}
.side-menu :deep(.el-menu-item) {
  height: 44px;
  line-height: 44px;
  border-radius: 10px;
  margin-bottom: 4px;
  font-size: 14px;
}
.side-menu :deep(.el-menu-item.is-active) {
  color: var(--pms-primary);
  background: #eef3ff;
  font-weight: 600;
}
@media (max-width: 760px) {
  .app-sidebar {
    width: 100%;
    flex: 0 0 auto;
    height: auto;
    position: static;
    border-right: none;
    border-bottom: 1px solid var(--pms-border);
  }
}
</style>

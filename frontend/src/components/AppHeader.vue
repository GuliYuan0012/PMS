<script setup>
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const router = useRouter()
const route = useRoute()

/** 菜单按角色渲染：住户 / 物业员工 / 系统管理员 */
const menus = computed(() => {
  if (auth.role === 'RESIDENT') {
    return [
      { index: '/orders', label: '工单列表' },
      { index: '/me/credit', label: '我的信用' },
      { index: '/my/bills', label: '我的账单' },
      { index: '/my/repairs', label: '我的报修' }
    ]
  }
  if (auth.role === 'STAFF') {
    return [
      { index: '/admin/orders', label: '工单管理' },
      { index: '/me/credit', label: '我的信用' },
      { index: '/admin/bills', label: '费用管理' }
    ]
  }
  if (auth.role === 'ADMIN') {
    return [
      { index: '/admin/users', label: '用户管理' },
      { index: '/me/credit', label: '我的信用' },
      { index: '/admin/houses', label: '基础数据' },
      { index: '/admin/permissions', label: '权限配置' },
      { index: '/admin/ranking-config', label: '排名配置' }
    ]
  }
  return []
})

const roleLabel = computed(() => ({
  RESIDENT: '住户',
  STAFF: '物业员工',
  ADMIN: '系统管理员'
})[auth.role] || '')

function onSelect(index) {
  router.push(index)
}

function handleLogout() {
  auth.logout()
  router.push('/login')
}
</script>

<template>
  <header class="app-header">
    <div class="brand" @click="router.push('/')">
      物业管理系统
      <span class="app-tag">PMS</span>
    </div>

    <el-menu
      v-if="auth.isLoggedIn && menus.length"
      mode="horizontal"
      :default-active="route.path"
      :ellipsis="false"
      class="menu"
      @select="onSelect"
    >
      <el-menu-item v-for="m in menus" :key="m.index" :index="m.index">
        {{ m.label }}
      </el-menu-item>
    </el-menu>

    <div class="right">
      <template v-if="auth.isLoggedIn">
        <el-tag type="info" effect="plain" round>{{ roleLabel }}</el-tag>
        <span class="user">{{ auth.user?.realName }}</span>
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
  gap: 24px;
  padding: 0 24px;
  height: 62px;
  background: rgba(255, 255, 255, 0.86);
  backdrop-filter: saturate(180%) blur(12px);
  border-bottom: 1px solid var(--pms-border);
  position: sticky;
  top: 0;
  z-index: 100;
}
.brand {
  font-size: 17px;
  font-weight: 700;
  cursor: pointer;
  display: flex;
  align-items: center;
  gap: 10px;
  white-space: nowrap;
  letter-spacing: 0.5px;
}
.brand::before {
  content: "P";
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 30px;
  height: 30px;
  border-radius: 9px;
  color: #fff;
  font-size: 16px;
  font-weight: 800;
  background: linear-gradient(135deg, var(--pms-primary), var(--pms-accent));
  box-shadow: 0 4px 12px rgba(47, 107, 255, 0.35);
}
.app-tag {
  padding: 2px 8px;
  font-size: 11px;
  font-weight: 600;
  color: var(--pms-primary);
  background: #eaf0ff;
  border-radius: 999px;
  letter-spacing: 1px;
}
.menu {
  flex: 1;
  border-bottom: none !important;
  background: transparent;
}
.menu :deep(.el-menu-item) {
  height: 62px;
  border-radius: 10px;
  margin: 0 2px;
  font-size: 14px;
}
.menu :deep(.el-menu-item.is-active) {
  color: var(--pms-primary);
  background: #eef3ff;
  font-weight: 600;
}
.right {
  display: flex;
  align-items: center;
  gap: 10px;
  white-space: nowrap;
}
.user {
  color: var(--pms-muted);
  font-size: 14px;
}
</style>
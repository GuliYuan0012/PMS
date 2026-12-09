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
  height: 56px;
  background: #fff;
  border-bottom: 1px solid #e4e7ed;
}
.brand {
  font-size: 16px;
  font-weight: 600;
  cursor: pointer;
  display: flex;
  align-items: center;
  gap: 8px;
  white-space: nowrap;
}
.app-tag {
  padding: 1px 6px;
  font-size: 12px;
  color: #409eff;
  background: #ecf5ff;
  border-radius: 4px;
}
.menu {
  flex: 1;
  border-bottom: none;
}
.right {
  display: flex;
  align-items: center;
  gap: 8px;
  white-space: nowrap;
}
.user {
  color: #606266;
  font-size: 14px;
}
</style>

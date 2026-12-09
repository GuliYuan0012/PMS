import { createRouter, createWebHistory } from 'vue-router'
import { useAuthStore } from '@/stores/auth'

const routes = [
  {
    path: '/',
    name: 'home',
    component: () => import('@/views/HomeView.vue'),
    meta: { title: '首页' }
  },
  {
    path: '/login',
    name: 'login',
    component: () => import('@/views/LoginView.vue'),
    meta: { title: '登录', guestOnly: true }
  },
  {
    path: '/register',
    name: 'register',
    component: () => import('@/views/RegisterView.vue'),
    meta: { title: '注册', guestOnly: true }
  },
  {
    path: '/orders',
    name: 'orders',
    component: () => import('@/views/RepairOrderListView.vue'),
    meta: { title: '工单列表', requiresAuth: true, roles: ['RESIDENT', 'STAFF', 'ADMIN'] }
  },
  {
    path: '/me/credit',
    name: 'my-credit',
    component: () => import('@/views/MyCreditView.vue'),
    meta: { title: '我的信用', requiresAuth: true, roles: ['RESIDENT', 'STAFF', 'ADMIN'] }
  },  // ===== 住户侧 =====
  {
    path: '/my/bills',
    name: 'my-bills',
    component: () => import('@/views/PlaceholderView.vue'),
    meta: { title: '我的账单', requiresAuth: true, roles: ['RESIDENT'] }
  },
  {
    path: '/my/repairs',
    name: 'my-repairs',
    component: () => import('@/views/PlaceholderView.vue'),
    meta: { title: '我的报修', requiresAuth: true, roles: ['RESIDENT'] }
  },
  // ===== 物业员工 =====
  {
    path: '/admin/orders',
    name: 'admin-orders',
    component: () => import('@/views/PlaceholderView.vue'),
    meta: { title: '工单管理', requiresAuth: true, roles: ['STAFF'] }
  },
  {
    path: '/admin/bills',
    name: 'admin-bills',
    component: () => import('@/views/PlaceholderView.vue'),
    meta: { title: '费用管理', requiresAuth: true, roles: ['STAFF'] }
  },
  {
    path: '/admin/ranking-config',
    name: 'ranking-config',
    component: () => import('@/views/RankingConfigView.vue'),
    meta: { title: '排名配置', requiresAuth: true, roles: ['ADMIN'] }
  },  // ===== 系统管理员 =====
  {
    path: '/admin/users',
    name: 'admin-users',
    component: () => import('@/views/PlaceholderView.vue'),
    meta: { title: '用户管理', requiresAuth: true, roles: ['ADMIN'] }
  },
  {
    path: '/admin/houses',
    name: 'admin-houses',
    component: () => import('@/views/PlaceholderView.vue'),
    meta: { title: '基础数据', requiresAuth: true, roles: ['ADMIN'] }
  },
  {
    path: '/admin/permissions',
    name: 'admin-permissions',
    component: () => import('@/views/PlaceholderView.vue'),
    meta: { title: '权限配置', requiresAuth: true, roles: ['ADMIN'] }
  },
  {
    path: '/403',
    name: 'forbidden',
    component: () => import('@/views/ForbiddenView.vue'),
    meta: { title: '无权访问' }
  },
  {
    path: '/:pathMatch(.*)*',
    redirect: '/'
  }
]

const router = createRouter({
  history: createWebHistory(),
  routes
})

router.beforeEach((to) => {
  const auth = useAuthStore()

  // 已登录用户不再进入登录/注册页
  if (to.meta.guestOnly && auth.isLoggedIn) {
    return { path: '/' }
  }

  // 需要登录
  if (to.meta.requiresAuth && !auth.isLoggedIn) {
    return { path: '/login', query: { redirect: to.fullPath } }
  }

  // 角色限制
  if (to.meta.roles && !to.meta.roles.includes(auth.role)) {
    return { path: '/403' }
  }

  return true
})

router.afterEach((to) => {
  document.title = to.meta?.title ? `${to.meta.title} - 物业管理系统` : '物业管理系统'
})

export default router

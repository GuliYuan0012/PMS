import { createRouter, createWebHistory } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import { startRouteProgress, doneRouteProgress } from '@/composables/useRouteProgress'

const routes = [
  {
    path: '/',
    name: 'home',
    // 骨架首页已移除：按登录状态与角色直达各自的业务首页
    redirect: () => {
      const auth = useAuthStore()
      if (!auth.isLoggedIn) return '/login'
      if (auth.role === 'ADMIN') return '/workbench'
      if (auth.role === 'STAFF') return '/workbench'
      return '/home'
    }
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
    path: '/workbench',
    name: 'workbench',
    component: () => import('@/views/WorkbenchView.vue'),
    meta: { title: '工作台', requiresAuth: true, roles: ['STAFF', 'ADMIN'] }
  },
  {
    path: '/home',
    name: 'resident-home',
    component: () => import('@/views/ResidentHomeView.vue'),
    meta: { title: '首页', requiresAuth: true, roles: ['RESIDENT'] }
  },
  {
    path: '/orders',
    name: 'orders',
    component: () => import('@/views/RepairOrderListView.vue'),
    meta: { title: '工单列表', requiresAuth: true, roles: ['RESIDENT'] }
  },
  {
    // 旧的「我的信用」入口改为跳转个人中心，保持旧链接可用
    path: '/me/credit',
    redirect: '/me/profile'
  },
  {
    path: '/me/profile',
    name: 'profile',
    component: () => import('@/views/ProfileView.vue'),
    meta: { title: '个人中心', requiresAuth: true, roles: ['RESIDENT', 'STAFF', 'ADMIN'] }
  },  {
    path: '/notices',
    name: 'notices',
    component: () => import('@/views/NoticesView.vue'),
    meta: { title: '公告通知', requiresAuth: true, roles: ['RESIDENT'] }
  },
  {
    path: '/admin/notices',
    name: 'admin-notices',
    component: () => import('@/views/AdminNoticesView.vue'),
    meta: { title: '公告管理', requiresAuth: true, roles: ['STAFF', 'ADMIN'] }
  },
  {
    path: '/visitors',
    name: 'visitors',
    component: () => import('@/views/VisitorsView.vue'),
    meta: { title: '访客预约', requiresAuth: true, roles: ['RESIDENT'] }
  },
  {
    path: '/admin/visitors',
    name: 'admin-visitors',
    component: () => import('@/views/AdminVisitorsView.vue'),
    meta: { title: '访客审核', requiresAuth: true, roles: ['STAFF', 'ADMIN'] }
  },
  {
    path: '/invoices',
    name: 'invoices',
    component: () => import('@/views/InvoicesView.vue'),
    meta: { title: '我的发票', requiresAuth: true, roles: ['RESIDENT'] }
  },
  {
    path: '/admin/invoices',
    name: 'admin-invoices',
    component: () => import('@/views/AdminInvoiceView.vue'),
    meta: { title: '发票管理', requiresAuth: true, roles: ['STAFF', 'ADMIN'] }
  },
  {
    path: '/messages',
    name: 'messages',
    component: () => import('@/views/MessagesView.vue'),
    meta: { title: '消息中心', requiresAuth: true, roles: ['RESIDENT', 'STAFF', 'ADMIN'] }
  },
  // ===== 住户侧 =====
  {
    path: '/my/bills',
    name: 'my-bills',
    component: () => import('@/views/MyBillsView.vue'),
    meta: { title: '我的账单', requiresAuth: true, roles: ['RESIDENT'] }
  },
  {
    path: '/my/repairs/new',
    name: 'repair-create',
    component: () => import('@/views/RepairCreateView.vue'),
    meta: { title: '我要报修', requiresAuth: true, roles: ['RESIDENT'] }
  },
  {
    path: '/my/repairs',
    name: 'my-repairs',
    component: () => import('@/views/MyRepairsView.vue'),
    meta: { title: '我的报修', requiresAuth: true, roles: ['RESIDENT'] }
  },
  // ===== 物业员工 =====
  {
    path: '/admin/orders',
    name: 'admin-orders',
    component: () => import('@/views/AdminOrdersView.vue'),
    meta: { title: '工单管理', requiresAuth: true, roles: ['STAFF', 'ADMIN'] }
  },
  {
    path: '/admin/bills',
    name: 'admin-bills',
    component: () => import('@/views/AdminBillsView.vue'),
    meta: { title: '费用管理', requiresAuth: true, roles: ['STAFF', 'ADMIN'] }
  },
  {
    path: '/admin/ranking-config',
    name: 'ranking-config',
    component: () => import('@/views/RankingConfigView.vue'),
    meta: { title: '排名配置', requiresAuth: true, roles: ['ADMIN'] }
  },  {
    path: '/admin/overview',
    name: 'admin-overview',
    component: () => import('@/views/AdminHouseOverviewView.vue'),
    meta: { title: '房屋总览', requiresAuth: true, roles: ['ADMIN'] }
  },  {
    path: '/admin/projects',
    name: 'admin-projects',
    component: () => import('@/views/AdminProjectsView.vue'),
    meta: { title: '小区管理', requiresAuth: true, roles: ['ADMIN'] }
  },  {
    path: '/admin/properties',
    name: 'admin-properties',
    component: () => import('@/views/AdminPropertyStructureView.vue'),
    meta: { title: '房产结构', requiresAuth: true, roles: ['ADMIN'] }
  },  {
    path: '/admin/dashboard',
    name: 'admin-dashboard',
    component: () => import('@/views/DashboardView.vue'),
    meta: { title: '经营看板', requiresAuth: true, roles: ['STAFF', 'ADMIN'] }
  },
  {
    path: '/admin/devices',
    name: 'admin-devices',
    component: () => import('@/views/AdminDevicesView.vue'),
    meta: { title: '设备管理', requiresAuth: true, roles: ['STAFF', 'ADMIN'] }
  },
  {
    path: '/admin/inspections/submit',
    name: 'admin-inspection-submit',
    component: () => import('@/views/InspectionSubmitView.vue'),
    meta: { title: '巡检提交', requiresAuth: true, roles: ['STAFF', 'ADMIN'] }
  },
  {
    path: '/admin/inspections',
    name: 'admin-inspections',
    component: () => import('@/views/AdminInspectionView.vue'),
    meta: { title: '巡检管理', requiresAuth: true, roles: ['STAFF', 'ADMIN'] }
  },
  {
    path: '/admin/leases',
    name: 'admin-leases',
    component: () => import('@/views/AdminLeaseView.vue'),
    meta: { title: '租赁合同', requiresAuth: true, roles: ['STAFF', 'ADMIN'] }
  },
  {
    path: '/admin/keys',
    name: 'admin-keys',
    component: () => import('@/views/AdminKeyView.vue'),
    meta: { title: '钥匙管理', requiresAuth: true, roles: ['STAFF', 'ADMIN'] }
  },
  {
    path: '/admin/renovations',
    name: 'admin-renovations',
    component: () => import('@/views/AdminRenovationView.vue'),
    meta: { title: '装修备案', requiresAuth: true, roles: ['STAFF', 'ADMIN'] }
  },
  {
    path: '/admin/finance-report',
    name: 'admin-finance-report',
    component: () => import('@/views/FinanceReportView.vue'),
    meta: { title: '财务报表', requiresAuth: true, roles: ['STAFF', 'ADMIN'] }
  },
  {
    path: '/admin/configs',
    name: 'admin-configs',
    component: () => import('@/views/AdminConfigView.vue'),
    meta: { title: '系统配置', requiresAuth: true, roles: ['ADMIN'] }
  },
  {
    path: '/admin/login-logs',
    name: 'admin-login-logs',
    component: () => import('@/views/AdminLoginLogView.vue'),
    meta: { title: '登录日志', requiresAuth: true, roles: ['ADMIN'] }
  },
  {
    path: '/admin/parking',
    name: 'admin-parking',
    component: () => import('@/views/PlaceholderView.vue'),
    meta: { title: '停车管理', requiresAuth: true, roles: ['STAFF', 'ADMIN'] }
  },
  {
    path: '/admin/audit-logs',
    name: 'admin-audit-logs',
    component: () => import('@/views/PlaceholderView.vue'),
    meta: { title: '审计日志', requiresAuth: true, roles: ['ADMIN'] }
  },
  {
    path: '/admin/jobs',
    name: 'admin-jobs',
    component: () => import('@/views/AdminJobsView.vue'),
    meta: { title: '定时任务', requiresAuth: true, roles: ['ADMIN'] }
  },
  // ===== 系统管理员 =====
  {
    path: '/admin/consistency-check',
    name: 'admin-consistency-check',
    component: () => import('@/views/AdminConsistencyCheckView.vue'),
    meta: { title: '一致性校验', requiresAuth: true, roles: ['ADMIN'] }
  },
  {
    path: '/admin/users',
    name: 'admin-users',
    component: () => import('@/views/AdminUsersView.vue'),
    meta: { title: '用户管理', requiresAuth: true, roles: ['ADMIN'] }
  },
  {
    path: '/admin/houses',
    name: 'admin-houses',
    component: () => import('@/views/AdminHousesView.vue'),
    meta: { title: '基础数据', requiresAuth: true, roles: ['ADMIN'] }
  },
  {
    path: '/admin/permissions',
    name: 'admin-permissions',
    component: () => import('@/views/AdminPermissionsView.vue'),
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
    name: 'not-found',
    component: () => import('@/views/NotFoundView.vue'),
    meta: { title: '页面不存在' }
  }
]

const router = createRouter({
  history: createWebHistory(),
  routes
})

router.beforeEach((to) => {
  startRouteProgress()
  const auth = useAuthStore()

  // 已登录用户不再进入登录/注册页
  if (to.meta.guestOnly && auth.isLoggedIn) {
    return { path: '/' }
  }

  // 需要登录
  if (to.meta.requiresAuth && !auth.isLoggedIn) {
    return { path: '/login', query: { redirect: to.fullPath } }
  }

  // 住户端不暴露任何管理端路由入口；直接访问管理端路径一律进入无权限页
  if (auth.role === 'RESIDENT' && to.path.startsWith('/admin')) {
    return { path: '/403' }
  }

  // 角色限制（路由级隐藏：admin 路由只允许 STAFF/ADMIN 等对应角色）
  if (to.meta.roles && !to.meta.roles.includes(auth.role)) {
    return { path: '/403' }
  }

  return true
})

router.afterEach((to) => {
  doneRouteProgress()
  document.title = to.meta?.title ? `${to.meta.title} - 物业管理系统` : '物业管理系统'
})

router.onError(() => {
  doneRouteProgress()
})

export default router

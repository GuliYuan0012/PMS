/**
 * 管理端（员工/超管）菜单配置：4 组，组内按使用频率排序。
 * - 员工只看到「日常运营」；超管看到全部 4 组。
 * - 不删除任何路由/权限点；本文件只描述菜单结构。
 * - 系统设置组默认折叠；其他组默认展开（见 AppSidebar default-openeds）。
 */
export const ADMIN_MENU_GROUPS = Object.freeze([
  {
    key: 'daily',
    title: '日常运营',
    icon: 'clipboard',
    defaultOpen: true,
    roles: ['STAFF', 'ADMIN'],
    items: [
      { key: 'orders', label: '工单管理', icon: 'wrench', path: '/admin/orders' },
      { key: 'bills', label: '费用管理', icon: 'receipt', path: '/admin/bills' },
      { key: 'visitors', label: '访客审核', icon: 'users', path: '/admin/visitors' },
      { key: 'inspections', label: '巡检任务', icon: 'clipboard', path: '/admin/inspections' },
      { key: 'parking', label: '停车管理', icon: 'compass', path: '/admin/parking' },
      { key: 'notices', label: '公告管理', icon: 'megaphone', path: '/admin/notices' }
    ]
  },
  {
    key: 'property',
    title: '房产档案',
    icon: 'building',
    defaultOpen: true,
    roles: ['ADMIN'],
    items: [
      { key: 'properties', label: '房产档案', icon: 'layers', path: '/admin/properties' },
      { key: 'leases', label: '合同', icon: 'file', path: '/admin/leases' }
    ]
  },
  {
    key: 'finance',
    title: '收费与报表',
    icon: 'wallet',
    defaultOpen: true,
    roles: ['ADMIN'],
    items: [
      { key: 'bill-out', label: '账单出账', icon: 'receipt', path: '/admin/bills?action=generate' },
      { key: 'payments', label: '缴费流水', icon: 'list', path: '/admin/bills?view=payments' },
      { key: 'finance-report', label: '财务报表', icon: 'wallet', path: '/admin/finance-report' },
      { key: 'dashboard', label: '看板', icon: 'chart', path: '/admin/dashboard' }
    ]
  },
  {
    key: 'system',
    title: '系统设置',
    icon: 'gear',
    defaultOpen: false,
    roles: ['ADMIN'],
    subGroups: [
      {
        key: 'system-access',
        title: '用户与权限',
        icon: 'users',
        defaultOpen: true,
        roles: ['ADMIN'],
        items: [
          { key: 'users', label: '用户管理', icon: 'users', path: '/admin/users' },
          { key: 'permissions', label: '权限配置', icon: 'shield', path: '/admin/permissions' }
        ]
      },
      {
        key: 'system-business',
        title: '业务配置',
        icon: 'gear',
        defaultOpen: true,
        roles: ['ADMIN'],
        items: [
          { key: 'ranking', label: '排名配置', icon: 'trophy', path: '/admin/ranking-config' },
          { key: 'configs', label: '配置中心', icon: 'gear', path: '/admin/configs' }
        ]
      },
      {
        key: 'system-ops',
        title: '运维',
        icon: 'clock',
        defaultOpen: true,
        roles: ['ADMIN'],
        items: [
          { key: 'jobs', label: '定时任务', icon: 'clock', path: '/admin/jobs' },
          { key: 'audit-logs', label: '审计日志', icon: 'list', path: '/admin/audit-logs' },
          { key: 'login-logs', label: '登录日志', icon: 'list', path: '/admin/login-logs' }
        ]
      }
    ]
  }
])

/** 当前角色可见的菜单分组（组内按配置顺序）。 */
export function menuGroupsForRole(role) {
  return ADMIN_MENU_GROUPS.filter((group) => group.roles.includes(role))
}

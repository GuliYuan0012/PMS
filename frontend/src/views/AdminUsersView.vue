<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import request from '@/api/request'
import ListPage from '@/components/ListPage.vue'
import PageGuide from '@/components/PageGuide.vue'
import ListActions from '@/components/ListActions.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import { statusOptions } from '@/config/statusMap'
import { DANGER_CONFIRM } from '@/config/confirmMessages'
import { formatDateTime } from '@/utils/format'

const loading = ref(false)
const list = ref([])
const total = ref(0)
const page = ref(1)
const pageSize = ref(10)
const query = reactive({ keyword: '', userType: '', status: '' })
const actingId = ref(null)

const typeText = { RESIDENT: '住户', STAFF: '物业员工', ADMIN: '系统管理员' }

const columns = [
  { prop: 'id', label: '#', width: 70, priority: 'low' },
  { prop: 'phone', label: '手机号', width: 140, priority: 'high' },
  { prop: 'realName', label: '姓名', width: 120, priority: 'high' },
  { prop: 'userType', label: '角色', width: 120, priority: 'high', slot: 'role' },
  { prop: 'status', label: '状态', width: 100, priority: 'high', slot: 'status' },
  { prop: 'createdAt', label: '注册时间', width: 180, priority: 'medium', formatter: (row) => formatDateTime(row.createdAt) }
]

const activeFilterCount = computed(() =>
  (query.keyword.trim() ? 1 : 0) + (query.userType ? 1 : 0) + (query.status ? 1 : 0))

async function load() {
  loading.value = true
  try {
    const data = await request.get('/admin/users', {
      params: {
        page: page.value,
        pageSize: pageSize.value,
        keyword: query.keyword || undefined,
        userType: query.userType || undefined,
        status: query.status || undefined
      }
    })
    list.value = data.list
    total.value = data.total
  } finally {
    loading.value = false
  }
}

function search() {
  page.value = 1
  load()
}

function reset() {
  query.keyword = ''
  query.userType = ''
  query.status = ''
  page.value = 1
  load()
}

function onPageChange({ page: nextPage, pageSize: nextSize }) {
  page.value = nextPage
  if (nextSize && nextSize !== pageSize.value) {
    pageSize.value = nextSize
    page.value = 1
  }
  load()
}

async function toggle(row) {
  if (actingId.value) return
  actingId.value = row.id
  const next = row.status === 'ACTIVE' ? 'DISABLED' : 'ACTIVE'
  try {
    await request.patch(`/admin/users/${row.id}/status`, { status: next })
    ElMessage.success('已更新')
    await load()
  } catch {
    // 错误/只读拦截由全局拦截器提示
  } finally {
    actingId.value = null
  }
}

function onUserAction(key, row) {
  if (key === 'toggle') toggle(row)
}

function rowActions(row) {
  if (row.status === 'ACTIVE') {
    return [{
      key: 'toggle',
      label: '禁用账号',
      tooltip: '禁用账号',
      icon: 'ban',
      type: 'danger',
      loading: Number(actingId.value) === Number(row.id),
      confirm: DANGER_CONFIRM.disableUser(row.realName)
    }]
  }
  return [{
    key: 'toggle',
    label: '启用账号',
    tooltip: '启用账号',
    icon: 'check',
    type: 'success',
    loading: Number(actingId.value) === Number(row.id),
    confirm: DANGER_CONFIRM.enableUser(row.realName)
  }]
}

onMounted(load)
</script>

<template>
  <div class="guide-page">
    <PageGuide />
    <ListPage
    title="用户管理"
    subtitle="查看账号信息并启用/禁用账号"
    :columns="columns"
    :data="list"
    :loading="loading"
    :pagination="{ page, pageSize, total, pageSizes: [10, 20, 50] }"
    :hide-on-single-page="true"
    empty-text="暂无用户"
    empty-hint="还没有用户账号数据，注册后会显示在这里。"
    :active-filter-count="activeFilterCount"
    :filtered="activeFilterCount > 0"
    :actions-width="80"
    @search="search"
    @reset="reset"
    @clear-filters="reset"
    @page-change="onPageChange"
  >
    <template #filters>
      <el-input v-model="query.keyword" placeholder="手机号 / 姓名" clearable @keyup.enter="search" />
      <el-select v-model="query.userType" placeholder="全部角色" clearable>
        <el-option label="住户" value="RESIDENT" />
        <el-option label="物业员工" value="STAFF" />
        <el-option label="系统管理员" value="ADMIN" />
      </el-select>
      <el-select v-model="query.status" placeholder="全部状态" clearable>
          <el-option v-for="opt in statusOptions('USER')" :key="opt.value" :label="opt.label" :value="opt.value" />
      </el-select>
    </template>
    <template #role="{ row }">{{ typeText[row.userType] || row.userType }}</template>
    <template #status="{ row }">
      <StatusBadge module="USER" :status="row.status" size="sm" />
    </template>
    <template #row-actions="{ row }">
      <ListActions :row="row" :actions="rowActions(row)" @action="onUserAction" />
    </template>
    </ListPage>
  </div>
</template>

<style scoped>
.guide-page { display: flex; flex-direction: column; gap: var(--pms-spacing-12); width: 100%; }
</style>

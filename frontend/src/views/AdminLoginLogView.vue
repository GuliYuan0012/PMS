<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { listLoginLogs, downloadLoginLogs } from '@/api/loginlog'
import ListPage from '@/components/ListPage.vue'
import PageGuide from '@/components/PageGuide.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import { statusOptions } from '@/config/statusMap'
import ResponsiveDatePicker from '@/components/ResponsiveDatePicker.vue'
import { formatDateTime } from '@/utils/format'
import { friendlyError } from '@/utils/error'

const loading = ref(false)
const exporting = ref(false)
const list = ref([])
const total = ref(0)
const page = ref(1)
const pageSize = ref(20)
const filter = reactive({ result: '', phone: '', startDate: '', endDate: '' })

const columns = [
  { prop: 'id', label: '日志ID', width: 80, priority: 'low' },
  { prop: 'user', label: '用户', width: 150, priority: 'high', slot: 'user' },
  { prop: 'ip', label: 'IP', width: 150, priority: 'high' },
  { prop: 'user_agent', label: 'User-Agent', minWidth: 220, priority: 'low' },
  { prop: 'result', label: '结果', width: 90, priority: 'high', slot: 'result' },
  { prop: 'reason', label: '原因', minWidth: 130, priority: 'medium' },
  { prop: 'created_at', label: '时间', width: 170, priority: 'high', formatter: (row) => formatDateTime(row.created_at) }
]

const activeFilterCount = computed(() =>
  (filter.result ? 1 : 0) + (filter.phone.trim() ? 1 : 0) +
  (filter.startDate ? 1 : 0) + (filter.endDate ? 1 : 0))

async function load() {
  loading.value = true
  try {
    const data = await listLoginLogs({
      page: page.value,
      pageSize: pageSize.value,
      result: filter.result || undefined,
      phone: filter.phone || undefined,
      startDate: filter.startDate || undefined,
      endDate: filter.endDate || undefined
    })
    list.value = data.list || []
    total.value = data.total || 0
  } finally {
    loading.value = false
  }
}

function search() {
  page.value = 1
  load()
}

function reset() {
  Object.assign(filter, { result: '', phone: '', startDate: '', endDate: '' })
  search()
}

function onPageChange({ page: nextPage, pageSize: nextSize }) {
  page.value = nextPage
  if (nextSize && nextSize !== pageSize.value) {
    pageSize.value = nextSize
    page.value = 1
  }
  load()
}

async function exportLogs() {
  exporting.value = true
  try {
    await downloadLoginLogs({
      result: filter.result || undefined,
      phone: filter.phone || undefined,
      startDate: filter.startDate || undefined,
      endDate: filter.endDate || undefined
    })
    ElMessage.success(total.value ? `登录日志已导出，共 ${total.value} 条` : '登录日志已导出')
  } catch (e) {
    ElMessage.error(friendlyError(e, { audience: 'admin' }))
  } finally {
    exporting.value = false
  }
}

onMounted(load)
</script>

<template>
  <div class="guide-page">
    <PageGuide />
    <ListPage
    title="登录日志"
    subtitle="记录登录成功 / 失败 / 锁定（只记录手机号、IP、UA，不记录密码）；IP 仅信任可信代理的 X-Forwarded-For"
    :columns="columns"
    :data="list"
    :loading="loading"
    :pagination="{ page, pageSize, total, pageSizes: [10, 20, 50] }"
    :hide-on-single-page="true"
    empty-text="暂无登录日志"
    empty-hint="系统记录登录成功、失败与锁定后会显示在这里。"
    :active-filter-count="activeFilterCount"
    :filtered="activeFilterCount > 0"
    show-export
    export-label="导出 Excel"
    :exporting="exporting"
    @search="search"
    @reset="reset"
    @clear-filters="reset"
    @page-change="onPageChange"
    @export="exportLogs"
  >
    <template #filters>
      <el-select v-model="filter.result" placeholder="全部结果" clearable>
          <el-option v-for="opt in statusOptions('LOGIN_RESULT')" :key="opt.value" :label="opt.label" :value="opt.value" />
        <el-option label="锁定" value="LOCKED" />
      </el-select>
      <el-input v-model="filter.phone" placeholder="手机号" clearable @keyup.enter="search" />
      <ResponsiveDatePicker v-model="filter.startDate" type="date" value-format="YYYY-MM-DD" placeholder="开始日期" />
      <ResponsiveDatePicker v-model="filter.endDate" type="date" value-format="YYYY-MM-DD" placeholder="结束日期" />
    </template>
    <template #user="{ row }">
      {{ row.real_name || '—' }}
      <div class="sub">{{ row.phone || '' }}</div>
    </template>
    <template #result="{ row }">
      <StatusBadge module="LOGIN_RESULT" :status="row.result" size="sm" />
    </template>
    </ListPage>
  </div>
</template>

<style scoped>
.guide-page { display: flex; flex-direction: column; gap: var(--pms-spacing-12); width: 100%; }
.sub { color: var(--pms-muted); font-size: var(--pms-font-size-12); }
</style>

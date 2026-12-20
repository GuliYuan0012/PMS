<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { listTasks } from '@/api/inspection'
import { formatDateTime } from '@/utils/format'
import ResponsiveTable from '@/components/ResponsiveTable.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import AppIcon from '@/components/AppIcon.vue'

const router = useRouter()

const PLAN_TYPES = { DAILY: '日检', WEEKLY: '周检', MONTHLY: '月检', YEARLY: '年检' }

function localToday() {
  const now = new Date()
  const y = now.getFullYear()
  const m = String(now.getMonth() + 1).padStart(2, '0')
  const d = String(now.getDate()).padStart(2, '0')
  return `${y}-${m}-${d}`
}

const today = localToday()
const loading = ref(false)
const allTasks = ref([])
const page = ref(1)
const pageSize = ref(10)

const columns = [
  { prop: 'plan_name', label: '巡检计划', minWidth: 170, priority: 'high' },
  { prop: 'inspection_type', label: '类型', width: 90, priority: 'high', slot: 'type' },
  { prop: 'area', label: '区域 / 设备', minWidth: 140, priority: 'high', slot: 'target' },
  { prop: 'planned_at', label: '计划时间', width: 170, priority: 'high', formatter: (row) => formatDateTime(row.planned_at) },
  { prop: 'status', label: '状态', width: 100, priority: 'high', slot: 'status' }
]

const total = computed(() => allTasks.value.length)
const pagedRows = computed(() => {
  const start = (page.value - 1) * pageSize.value
  return allTasks.value.slice(start, start + pageSize.value)
})

async function load() {
  loading.value = true
  try {
    // 既有任务接口没有日期筛选：按 PENDING 查询并在前端保留今日计划任务
    const all = []
    let current = 1
    let totalCount = 0
    while (current <= 50) {
      const data = await listTasks({ page: current, pageSize: 50, status: 'PENDING' })
      const rows = data.list || []
      all.push(...rows)
      totalCount = Number(data.total || all.length)
      if (all.length >= totalCount || !rows.length) break
      current += 1
    }
    allTasks.value = all
      .filter((task) => String(task.planned_at || task.period_key || '').slice(0, 10) === today)
      .sort((a, b) => String(a.planned_at || '').localeCompare(String(b.planned_at || '')))
    const pages = Math.max(1, Math.ceil(allTasks.value.length / pageSize.value))
    if (page.value > pages) page.value = pages
  } finally {
    loading.value = false
  }
}

function onPageChange({ page: nextPage, pageSize: nextSize }) {
  page.value = nextPage
  if (nextSize && nextSize !== pageSize.value) {
    pageSize.value = nextSize
    page.value = 1
  }
}

function targetText(row) {
  return row.device_name || row.area || '—'
}

function goInspect(row) {
  router.push({
    path: '/admin/inspections/submit',
    query: { taskId: row.id, planId: row.plan_id }
  })
}

onMounted(load)
</script>

<template>
  <div class="page">
    <div class="page-head">
      <h2 class="page-title">巡检任务</h2>
      <p class="page-subtitle">仅显示今日待巡检任务（{{ today }}）</p>
    </div>

    <ResponsiveTable
      :columns="columns"
      :data="pagedRows"
      :loading="loading"
      row-key="id"
      :pagination="{ page, pageSize, total, pageSizes: [10, 20, 50] }"
      :hide-on-single-page="true"
      empty-text="今日暂无待巡检任务"
      empty-hint="仅显示今天的待巡检任务；完成提交后会从列表移除"
      :actions-width="100"
      @page-change="onPageChange"
    >
      <template #type="{ row }">{{ PLAN_TYPES[row.inspection_type] || row.inspection_type || '—' }}</template>
      <template #target="{ row }">{{ targetText(row) }}</template>
      <template #status="{ row }">
        <StatusBadge module="INSPECTION_TASK" :status="row.status" size="sm" />
      </template>
      <template #actions="{ row }">
        <el-button type="primary" link @click="goInspect(row)">
          去巡检<AppIcon name="chevron-right" :size="14" />
        </el-button>
      </template>
    </ResponsiveTable>
  </div>
</template>

<style scoped>
.page {
  display: flex;
  flex-direction: column;
  gap: var(--pms-spacing-16);
  width: 100%;
  max-width: 1180px;
  margin: 0 auto;
}
@media (max-width: 767.98px) {
  .page { max-width: none; }
}
</style>

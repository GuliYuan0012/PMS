<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { pendingOrders, approveOrder, rejectOrder } from '@/api/admin'
import { ORDER_CATEGORY, ORDER_URGENCY, label } from '@/utils/labels'
import { formatDateTime } from '@/utils/format'
import { DANGER_CONFIRM } from '@/config/confirmMessages'
import { statusLabel } from '@/config/statusMap'
import ListPage from '@/components/ListPage.vue'
import ListActions from '@/components/ListActions.vue'
import ResponsiveBatchActions from '@/components/ResponsiveBatchActions.vue'
import ResponsiveSheet from '@/components/ResponsiveSheet.vue'
import StatusBadge from '@/components/StatusBadge.vue'

const route = useRoute()
const router = useRouter()
const statusQuery = computed(() => String(route.query.status || '').toUpperCase())

const loading = ref(false)
const list = ref([])
const total = ref(0)
const page = ref(1)
const pageSize = ref(10)
const selection = ref([])

const filter = reactive({ category: '', keyword: '' })
const activeFilterCount = computed(() =>
  (filter.category ? 1 : 0) + (filter.keyword.trim() ? 1 : 0))

const columns = [
  { prop: 'id', label: '#', width: 70, priority: 'low' },
  { prop: 'houseId', label: '房屋', width: 90, priority: 'medium' },
  { prop: 'category', label: '类别', width: 110, priority: 'high', slot: 'category' },
  { prop: 'description', label: '描述', minWidth: 200, priority: 'high' },
  { prop: 'status', label: '状态', width: 110, priority: 'high', slot: 'status' },
  { prop: 'urgency', label: '紧急度', width: 110, priority: 'high', slot: 'urgency' },
  { prop: 'createdAt', label: '提交时间', width: 180, priority: 'high', formatter: (row) => formatDateTime(row.createdAt) }
]

const batchActions = [
  { key: 'approve', label: '批量通过（指派给自己）', type: 'primary' },
  { key: 'reject', label: '批量驳回', type: 'danger' }
]

const dialog = ref(false)
const current = ref(null)
const form = reactive({ assigneeId: '', reason: '' })
const mode = ref('approve')

async function load() {
  loading.value = true
  try {
    const data = await pendingOrders(
      page.value,
      pageSize.value,
      filter.category || undefined,
      filter.keyword.trim() || undefined
    )
    list.value = data.list
    total.value = data.total
  } finally {
    loading.value = false
  }
}

function refresh() {
  selection.value = []
  load()
}

function onSearch() {
  page.value = 1
  selection.value = []
  load()
}

function clearStatusQuery() {
  const query = { ...route.query }
  delete query.status
  router.replace({ path: route.path, query })
}

function onReset() {
  filter.category = ''
  filter.keyword = ''
  page.value = 1
  selection.value = []
  load()
}

function onPageChange({ page: nextPage, pageSize: nextSize }) {
  page.value = nextPage
  if (nextSize && nextSize !== pageSize.value) {
    pageSize.value = nextSize
    page.value = 1
  }
  selection.value = []
  load()
}

function open(row, type) {
  current.value = row
  mode.value = type
  form.assigneeId = ''
  form.reason = ''
  dialog.value = true
}

async function submit() {
  if (mode.value === 'approve') {
    await approveOrder(current.value.id, form.assigneeId ? Number(form.assigneeId) : undefined)
    ElMessage.success('已审核通过并派单')
  } else {
    if (!form.reason.trim()) {
      ElMessage.warning('请填写驳回原因，住户会看到这条说明')
      return
    }
    await rejectOrder(current.value.id, form.reason)
    ElMessage.success('已驳回')
  }
  dialog.value = false
  selection.value = []
  load()
}

function rowActions(row) {
  return [
    { key: 'approve', label: '通过派单', icon: 'check', type: 'success', confirm: false },
    {
      key: 'reject', label: '驳回', icon: 'x', type: 'danger',
      confirm: DANGER_CONFIRM.rejectOrder(row.id)
    }
  ]
}

function onRowAction(key, row) {
  open(row, key === 'approve' ? 'approve' : 'reject')
}

async function handleBatch(action) {
  const rows = [...selection.value]
  if (!rows.length) return

  if (action === 'approve') {
    try {
      await ElMessageBox.confirm(
        `确认通过所选 ${rows.length} 条工单并指派给自己？`, '批量通过',
        { type: 'warning', confirmButtonText: '确认通过', cancelButtonText: '取消' }
      )
    } catch {
      return
    }
    let ok = 0
    let fail = 0
    for (const row of rows) {
      try {
        await approveOrder(row.id)
        ok += 1
      } catch {
        fail += 1
      }
    }
    if (fail) ElMessage.warning(`批量通过完成：成功 ${ok} 条，失败 ${fail} 条`)
    else ElMessage.success(`已通过 ${ok} 条工单`)
  }

  if (action === 'reject') {
    let reason = ''
    try {
      const res = await ElMessageBox.prompt(
        DANGER_CONFIRM.batchRejectOrders(rows.length) + '\n请输入驳回理由（将应用到所选工单）。', '批量驳回',
        {
          type: 'warning',
          confirmButtonText: '确认驳回',
          cancelButtonText: '取消',
          inputType: 'textarea',
          inputPlaceholder: '如：信息不完整，请补充描述',
          inputValidator: (v) => (v && v.trim() ? true : '请填写驳回原因，住户会看到这条说明')
        }
      )
      reason = res.value.trim()
    } catch {
      return
    }
    let ok = 0
    let fail = 0
    for (const row of rows) {
      try {
        await rejectOrder(row.id, reason)
        ok += 1
      } catch {
        fail += 1
      }
    }
    if (fail) ElMessage.warning(`批量驳回完成：成功 ${ok} 条，失败 ${fail} 条`)
    else ElMessage.success(`已驳回 ${ok} 条工单`)
  }

  selection.value = []
  await load()
}

onMounted(load)
</script>

<template>
  <ListPage
    title="工单管理"
    subtitle="审核住户报修并派单给维修工"
    :columns="columns"
    :data="list"
    :loading="loading"
    selectable
    v-model:selection="selection"
    :pagination="{ page, pageSize, total, pageSizes: [10, 20, 50] }"
    :hide-on-single-page="true"
    empty-text="暂无待受理工单"
    empty-hint="当前没有待受理工单，可调整类别/关键字筛选"
    :active-filter-count="activeFilterCount"
    :actions-width="90"
    @search="onSearch"
    @reset="onReset"
    @page-change="onPageChange"
  >
    <template #header-actions>
      <el-button @click="refresh">刷新</el-button>
    </template>
    <template #filters>
      <el-tag
        v-if="statusQuery"
        type="warning"
        effect="plain"
        closable
        @close="clearStatusQuery"
      >仅看：{{ statusLabel('REPAIR_ORDER', statusQuery, 'admin') }}</el-tag>
      <el-select v-model="filter.category" placeholder="工单类别" clearable>
        <el-option v-for="(text, value) in ORDER_CATEGORY" :key="value" :label="text" :value="value" />
      </el-select>
      <el-input v-model="filter.keyword" placeholder="搜索描述关键字" clearable @keyup.enter="onSearch" />
    </template>
    <template #batch>
      <ResponsiveBatchActions
        :actions="batchActions"
        :selected-count="selection.length"
        @action="handleBatch"
      />
    </template>
    <template #category="{ row }">{{ label(ORDER_CATEGORY, row.category) }}</template>
    <template #status="{ row }">
      <StatusBadge module="REPAIR_ORDER" :status="row.status" size="sm" />
    </template>
    <template #urgency="{ row }">
      <el-tag
        :type="row.urgency === 'EMERGENCY' ? 'danger' : row.urgency === 'URGENT' ? 'warning' : 'info'"
        size="small"
      >
        {{ label(ORDER_URGENCY, row.urgency) }}
      </el-tag>
    </template>
    <template #row-actions="{ row }">
      <ListActions :row="row" :actions="rowActions(row)" @action="onRowAction" />
    </template>
  </ListPage>

  <ResponsiveSheet v-model="dialog" :title="mode === 'approve' ? '审核通过并派单' : '驳回工单'" width="440px" drawer-size="68%">
    <el-form label-width="90px">
      <template v-if="mode === 'approve'">
        <el-form-item label="维修工ID">
          <el-input v-model="form.assigneeId" placeholder="留空则指派给自己" />
        </el-form-item>
      </template>
      <template v-else>
        <el-form-item label="驳回理由">
          <el-input v-model="form.reason" type="textarea" :rows="3" placeholder="如：信息不完整，请补充照片" />
        </el-form-item>
      </template>
    </el-form>
    <template #footer>
      <el-button @click="dialog = false">取消</el-button>
      <el-button type="primary" @click="submit">确定</el-button>
    </template>
  </ResponsiveSheet>
</template>

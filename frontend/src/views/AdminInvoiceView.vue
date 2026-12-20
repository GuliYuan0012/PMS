<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { adminInvoices, issueInvoice, cancelInvoice } from '@/api/invoice'
import ListPage from '@/components/ListPage.vue'
import ListActions from '@/components/ListActions.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import { statusOptions } from '@/config/statusMap'
import { DANGER_CONFIRM } from '@/config/confirmMessages'
import { formatDateTime, formatMoney } from '@/utils/format'

const TYPE = { NORMAL: '普票', SPECIAL: '专票' }

const loading = ref(false)
const actingId = ref(null)
const list = ref([])
const total = ref(0)
const page = ref(1)
const pageSize = ref(10)
const filter = reactive({ status: '', keyword: '' })

const columns = [
  { prop: 'id', label: '发票ID', width: 80, priority: 'low' },
  { prop: 'payment_id', label: '缴费ID', width: 80, priority: 'low' },
  { prop: 'owner_name', label: '业主', width: 100, priority: 'high' },
  { prop: 'house', label: '房屋', width: 120, priority: 'medium', slot: 'house' },
  { prop: 'title', label: '发票抬头', minWidth: 130, priority: 'high' },
  { prop: 'tax_no', label: '税号', width: 160, priority: 'low', slot: 'tax' },
  { prop: 'amount_fen', label: '金额', width: 100, priority: 'high', align: 'right', formatter: (row) => formatMoney(row.amount_fen) },
  { prop: 'invoice_type', label: '类型', width: 70, priority: 'medium', slot: 'type' },
  { prop: 'status', label: '状态', width: 90, priority: 'high', slot: 'status' },
  { prop: 'invoice_no', label: '发票号', width: 150, priority: 'high', slot: 'no' },
  { prop: 'issued_at', label: '开票时间', width: 165, priority: 'medium', formatter: (row) => formatDateTime(row.issued_at) }
]

const activeFilterCount = computed(() =>
  (filter.status ? 1 : 0) + (filter.keyword.trim() ? 1 : 0))

async function load() {
  loading.value = true
  try {
    const data = await adminInvoices({
      page: page.value,
      pageSize: pageSize.value,
      status: filter.status || undefined,
      keyword: filter.keyword || undefined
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
  filter.status = ''
  filter.keyword = ''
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

async function issue(row) {
  if (actingId.value) return
  let invoiceNo
  try {
    const res = await ElMessageBox.prompt(`为「${row.title}」开具发票（金额 ${formatMoney(row.amount_fen)}）`, '开具发票', {
      inputPlaceholder: '填写发票号，如 FP-2026-0001',
      inputValidator: (v) => (v && v.trim() ? true : '发票号不能为空')
    })
    invoiceNo = res.value
  } catch {
    return
  }
  actingId.value = row.id
  try {
    await issueInvoice(row.id, invoiceNo.trim())
    ElMessage.success('已开票')
    await load()
  } catch {
    // 拦截器已提示（发票号重复等）
  } finally {
    actingId.value = null
  }
}

async function cancel(row) {
  if (actingId.value) return
  let remark
  try {
    const res = await ElMessageBox.prompt(DANGER_CONFIRM.cancelInvoice(row.id, row.title), '作废发票', {
      inputPlaceholder: '作废原因（可选）',
      type: 'warning'
    })
    remark = res.value
  } catch {
    return
  }
  actingId.value = row.id
  try {
    await cancelInvoice(row.id, remark || null)
    ElMessage.success('已作废')
    await load()
  } catch {
    // 拦截器已提示
  } finally {
    actingId.value = null
  }
}

function rowActions(row) {
  const actions = []
  if (row.status === 'PENDING') {
    actions.push({ key: 'issue', label: '开票', icon: 'check', type: 'success', loading: Number(actingId.value) === Number(row.id), confirm: false })
  }
  if (row.status !== 'CANCELED') {
    actions.push({ key: 'cancel', label: '作废', icon: 'x', type: 'danger', loading: Number(actingId.value) === Number(row.id), confirm: false })
  }
  return actions
}

function onRowAction(key, row) {
  if (key === 'issue') issue(row)
  else if (key === 'cancel') cancel(row)
}

onMounted(load)
</script>

<template>
  <ListPage
    title="发票管理"
    subtitle="住户缴费后申请开票；可按业主/状态查询，管理端开具或作废"
    :columns="columns"
    :data="list"
    :loading="loading"
    :pagination="{ page, pageSize, total, pageSizes: [10, 20, 50] }"
    :hide-on-single-page="true"
    empty-text="暂无发票"
    empty-hint="住户提交开票申请后会显示在这里。"
    :active-filter-count="activeFilterCount"
    :filtered="activeFilterCount > 0"
    :actions-width="80"
    @search="search"
    @reset="reset"
    @clear-filters="reset"
    @page-change="onPageChange"
  >
    <template #filters>
      <el-select v-model="filter.status" placeholder="全部状态" clearable>
          <el-option v-for="opt in statusOptions('INVOICE')" :key="opt.value" :label="opt.label" :value="opt.value" />
      </el-select>
      <el-input v-model="filter.keyword" placeholder="业主/抬头/税号/发票号/手机" clearable @keyup.enter="search" />
    </template>
    <template #house="{ row }">{{ row.building_no }} {{ row.room_no }}</template>
    <template #tax="{ row }">{{ row.tax_no || '—' }}</template>
    <template #type="{ row }">{{ TYPE[row.invoice_type] || row.invoice_type }}</template>
    <template #status="{ row }">
      <StatusBadge module="INVOICE" :status="row.status" size="sm" />
    </template>
    <template #no="{ row }">{{ row.invoice_no || '—' }}</template>
    <template #row-actions="{ row }">
      <ListActions v-if="rowActions(row).length" :row="row" :actions="rowActions(row)" @action="onRowAction" />
      <span v-else class="sub">—</span>
    </template>
  </ListPage>
</template>

<style scoped>
.sub { color: var(--pms-muted); font-size: var(--pms-font-size-12); }
</style>

<script setup>
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { paymentList, sellerPaymentsAll, confirmPayment, rejectPayment } from '@/api/admin'
import request from '@/api/request'
import { PAYMENT_CHANNEL, label } from '@/utils/labels'
import { formatDateTime, formatMoney } from '@/utils/format'
import ListPage from '@/components/ListPage.vue'
import ListActions from '@/components/ListActions.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import ResponsiveSheet from '@/components/ResponsiveSheet.vue'
import { DANGER_CONFIRM } from '@/config/confirmMessages'
import { statusLabel } from '@/config/statusMap'

const route = useRoute()
const router = useRouter()
const statusFilter = computed(() => String(route.query.status || '').toUpperCase())
const pageTitle = computed(() => route.query.action === 'generate' ? '账单出账' : route.query.view === 'payments' ? '缴费流水' : '费用管理')
const pageSubtitle = computed(() => route.query.action === 'generate' ? '按账期批量生成住户账单' : route.query.view === 'payments' ? '查看并确认住户的缴费流水' : '确认或驳回住户的缴费流水')

const loading = ref(false)
const list = ref([])
const total = ref(0)
const page = ref(1)
const pageSize = ref(10)

const dialog = ref(false)
const current = ref(null)
const reason = ref('')

const genDialog = ref(false)
const feeItems = ref([])
const genForm = reactive({ period: '', feeItemId: '' })

const columns = [
  { prop: 'id', label: '#', width: 70, priority: 'low' },
  { prop: 'billId', label: '账单', width: 90, priority: 'medium' },
  { prop: 'payerId', label: '付款人', width: 100, priority: 'medium' },
  { prop: 'amountFen', label: '金额', width: 120, priority: 'high', align: 'right', formatter: (row) => formatMoney(row.amountFen) },
  { prop: 'channel', label: '渠道', width: 100, priority: 'high', slot: 'channel' },
  { prop: 'status', label: '状态', width: 110, priority: 'high', slot: 'status' },
  { prop: 'createdAt', label: '创建时间', width: 180, priority: 'high', formatter: (row) => formatDateTime(row.createdAt) }
]

async function openGenerate() {
  genForm.period = new Date().toISOString().slice(0, 7)
  genForm.feeItemId = ''
  feeItems.value = await request.get('/admin/fee-items')
  genDialog.value = true
}

async function doGenerate() {
  if (!genForm.period || !genForm.feeItemId) {
    ElMessage.warning('请选择账期和费用项目')
    return
  }
  const r = await request.post('/admin/bills/generate', {
    period: genForm.period,
    feeItemId: Number(genForm.feeItemId)
  })
  ElMessage.success(`出账完成：新增 ${r.inserted} 张，跳过 ${r.skipped} 张`)
  genDialog.value = false
}

async function load() {
  loading.value = true
  try {
    if (statusFilter.value) {
      // 现有 /payments/my 无状态筛选参数：工作台跳转时按状态聚合过滤（分页由前端切片）
      const all = await sellerPaymentsAll()
      const filtered = all.filter((row) => row.status === statusFilter.value)
      total.value = filtered.length
      const start = (page.value - 1) * pageSize.value
      list.value = filtered.slice(start, start + pageSize.value)
    } else {
      const data = await paymentList(page.value, pageSize.value)
      list.value = data.list
      total.value = data.total
    }
  } finally {
    loading.value = false
  }
}

function clearStatusFilter() {
  const query = { ...route.query }
  delete query.status
  router.replace({ path: route.path, query })
}

function onPageChange({ page: nextPage, pageSize: nextSize }) {
  page.value = nextPage
  if (nextSize && nextSize !== pageSize.value) {
    pageSize.value = nextSize
    page.value = 1
  }
  load()
}

async function confirm(row) {
  await confirmPayment(row.id)
  ElMessage.success('已确认收款')
  load()
}

function openReject(row) {
  current.value = row
  reason.value = ''
  dialog.value = true
}

async function submitReject() {
  if (!reason.value.trim()) {
    ElMessage.warning('请填写驳回原因')
    return
  }
  await rejectPayment(current.value.id, reason.value)
  ElMessage.success('已驳回')
  dialog.value = false
  load()
}

function rowActions(row) {
  if (row.status !== 'SUCCESS') return []
  return [
    { key: 'confirm', label: '确认收款', icon: 'check', type: 'success', confirm: `确认已收到该笔 ${formatMoney(row.amountFen)} 的款项？确认后该账单会继续按已缴金额结算。` },
    { key: 'reject', label: '驳回', icon: 'x', type: 'danger', confirm: DANGER_CONFIRM.rejectPayment(formatMoney(row.amountFen)) }
  ]
}

function onRowAction(key, row) {
  if (key === 'confirm') confirm(row)
  else if (key === 'reject') openReject(row)
}

onMounted(async () => {
  await load()
  if (route.query.action === 'generate') openGenerate()
})

watch(
  () => route.query.status,
  () => {
    page.value = 1
    load()
  }
)

watch(
  () => route.query.action,
  (action) => {
    if (action === 'generate') openGenerate()
  }
)
</script>

<template>
  <ListPage
    :title="pageTitle"
    :subtitle="pageSubtitle"
    :columns="columns"
    :data="list"
    :loading="loading"
    :pagination="{ page, pageSize, total, pageSizes: [10, 20, 50] }"
    :hide-on-single-page="true"
    empty-text="暂无缴费流水"
    empty-hint="可点击右上角「批量出账」生成账单后再查看；确认/驳回仅对成功流水开放"
    :actions-width="100"
    @page-change="onPageChange"
  >
    <template #header-actions>
      <el-tag
        v-if="statusFilter"
        type="warning"
        effect="plain"
        closable
        style="margin-right: 8px"
        @close="clearStatusFilter"
      >仅看：{{ statusLabel('PAYMENT', statusFilter) }}</el-tag>
      <el-button type="primary" @click="openGenerate">批量出账</el-button>
    </template>
    <template #channel="{ row }"><span :title="row.channel">{{ label(PAYMENT_CHANNEL, row.channel) }}</span></template>
    <template #status="{ row }">
      <StatusBadge module="PAYMENT" :status="row.status" size="sm" />
    </template>
    <template #row-actions="{ row }">
      <ListActions v-if="rowActions(row).length" :row="row" :actions="rowActions(row)" @action="onRowAction" />
      <span v-else class="muted">—</span>
    </template>
  </ListPage>

  <ResponsiveSheet v-model="genDialog" title="批量出账" width="420px" drawer-size="66%">
    <el-form label-width="90px">
      <el-form-item label="账期">
        <el-input v-model="genForm.period" placeholder="YYYY-MM" />
      </el-form-item>
      <el-form-item label="费用项">
        <el-select v-model="genForm.feeItemId" placeholder="选择费用项" style="width: 100%">
          <el-option v-for="f in feeItems" :key="f.id" :label="`${f.name}（¥${(f.unit_price_fen / 100).toFixed(2)}）`" :value="f.id" />
        </el-select>
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="genDialog = false">取消</el-button>
      <el-button type="primary" @click="doGenerate">生成账单</el-button>
    </template>
  </ResponsiveSheet>

  <ResponsiveSheet v-model="dialog" title="驳回缴费" width="420px" drawer-size="62%">
    <el-input v-model="reason" type="textarea" :rows="3" placeholder="请输入驳回理由" />
    <template #footer>
      <el-button @click="dialog = false">取消</el-button>
      <el-button type="primary" @click="submitReject">确定</el-button>
    </template>
  </ResponsiveSheet>
</template>

<style scoped>
.muted { color: var(--pms-color-text-placeholder); }
</style>

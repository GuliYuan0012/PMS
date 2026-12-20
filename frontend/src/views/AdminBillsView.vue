<script setup>
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import { sellerPaymentsAll, confirmPayment, rejectPayment } from '@/api/admin'
import request from '@/api/request'
import { PAYMENT_CHANNEL, label } from '@/utils/labels'
import { formatDateTime, formatMoney } from '@/utils/format'
import { DANGER_CONFIRM } from '@/config/confirmMessages'
import { useAuthStore } from '@/stores/auth'
import ResponsiveTable from '@/components/ResponsiveTable.vue'
import ResponsiveSheet from '@/components/ResponsiveSheet.vue'
import ResponsiveDatePicker from '@/components/ResponsiveDatePicker.vue'
import StatusBadge from '@/components/StatusBadge.vue'

const route = useRoute()
const auth = useAuthStore()

const activeTab = ref(route.query.action === 'generate' ? 'bills' : 'payments')
const pageTitle = computed(() => route.query.action === 'generate' ? '账单出账' : route.query.view === 'payments' ? '缴费流水' : '费用管理')
const pageSubtitle = computed(() => route.query.action === 'generate' ? '选择账期一键生成账单' : route.query.view === 'payments' ? '确认或驳回住户的缴费流水' : '确认缴费流水与管理账单')

// 待确认流水
const paymentsLoading = ref(false)
const pendingPayments = ref([])
const paymentPage = ref(1)
const paymentPageSize = ref(10)

const paymentColumns = [
  { prop: 'id', label: '流水号', width: 90, priority: 'high', formatter: (row) => `#${row.id}` },
  { prop: 'payerId', label: '业主', width: 110, priority: 'high', slot: 'owner' },
  { prop: 'billId', label: '房间', minWidth: 150, priority: 'high', slot: 'room' },
  { prop: 'amountFen', label: '金额', width: 120, priority: 'high', align: 'right', formatter: (row) => formatMoney(row.amountFen) },
  { prop: 'channel', label: '渠道', width: 100, priority: 'high', slot: 'channel' },
  { prop: 'createdAt', label: '时间', width: 170, priority: 'high', formatter: (row) => formatDateTime(row.createdAt) }
]

const pagedPayments = computed(() => {
  const start = (paymentPage.value - 1) * paymentPageSize.value
  return pendingPayments.value.slice(start, start + paymentPageSize.value)
})

// 账单列表
const billsLoading = ref(false)
const bills = ref([])
const billPage = ref(1)
const billPageSize = ref(10)

const billColumns = [
  { prop: 'room', label: '房间', minWidth: 150, priority: 'high', slot: 'billRoom' },
  { prop: 'fee_name', label: '费用项', width: 130, priority: 'high', slot: 'billFee' },
  { prop: 'period', label: '账期', width: 100, priority: 'high' },
  { prop: 'amount_fen', label: '金额', width: 120, priority: 'high', align: 'right', formatter: (row) => formatMoney(row.amount_fen) },
  { prop: 'status', label: '状态', width: 100, priority: 'high', slot: 'billStatus' }
]

const pagedBills = computed(() => {
  const start = (billPage.value - 1) * billPageSize.value
  return bills.value.slice(start, start + billPageSize.value)
})

const users = ref([])
const userMap = computed(() => Object.fromEntries(users.value.map((user) => [Number(user.id), user])))
const billMap = computed(() => Object.fromEntries(bills.value.map((bill) => [Number(bill.id), bill])))

function payerName(payment) {
  const user = userMap.value[Number(payment.payerId)]
  if (user?.realName) return user.realName
  return payment.payerId ? `业主 #${payment.payerId}` : '—'
}

function paymentRoom(payment) {
  const bill = billMap.value[Number(payment.billId)]
  if (!bill) return payment.billId ? `账单 #${payment.billId}` : '—'
  return `${bill.building_no || ''}栋${bill.unit_no || ''}单元${bill.room_no || ''}` || `房间 #${bill.house_id}`
}

function billRoom(bill) {
  return `${bill.building_no || ''}栋${bill.unit_no || ''}单元${bill.room_no || ''}` || `房间 #${bill.house_id}`
}

function billFee(bill) {
  return bill.fee_name || (bill.fee_item_id ? `费用项 #${bill.fee_item_id}` : '—')
}

async function fetchPaged(url, params = {}) {
  const all = []
  let current = 1
  let totalCount = 0
  while (current <= 50) {
    const data = await request.get(url, {
      params: { ...params, page: current, pageSize: 50 },
      silentError: true
    })
    const part = data.list || []
    all.push(...part)
    totalCount = Number(data.total || all.length)
    if (all.length >= totalCount || !part.length) break
    current += 1
  }
  return all
}

async function loadUsers() {
  // 员工无 user:read；管理员可拉取用户列表用于业主姓名
  if (auth.role !== 'ADMIN') return
  try {
    users.value = await fetchPaged('/admin/users')
  } catch {
    users.value = []
  }
}

async function loadPayments() {
  paymentsLoading.value = true
  try {
    const all = await sellerPaymentsAll()
    pendingPayments.value = all.filter((payment) => payment.status === 'SUCCESS')
    clampPaymentPage()
  } finally {
    paymentsLoading.value = false
  }
}

async function loadBills() {
  billsLoading.value = true
  try {
    bills.value = await fetchPaged('/admin/bills')
    clampBillPage()
  } finally {
    billsLoading.value = false
  }
}

function clampPaymentPage() {
  const pages = Math.max(1, Math.ceil(pendingPayments.value.length / paymentPageSize.value))
  if (paymentPage.value > pages) paymentPage.value = pages
}

function clampBillPage() {
  const pages = Math.max(1, Math.ceil(bills.value.length / billPageSize.value))
  if (billPage.value > pages) billPage.value = pages
}

function onPaymentPageChange({ page: nextPage, pageSize: nextSize }) {
  paymentPage.value = nextPage
  if (nextSize && nextSize !== paymentPageSize.value) {
    paymentPageSize.value = nextSize
    paymentPage.value = 1
  }
}

function onBillPageChange({ page: nextPage, pageSize: nextSize }) {
  billPage.value = nextPage
  if (nextSize && nextSize !== billPageSize.value) {
    billPageSize.value = nextSize
    billPage.value = 1
  }
}

// ---------------- 确认 / 驳回待确认流水 ----------------
const confirmingId = ref(null)

async function confirmRow(row) {
  if (confirmingId.value) return
  confirmingId.value = row.id
  try {
    await confirmPayment(row.id)
    pendingPayments.value = pendingPayments.value.filter((item) => item.id !== row.id)
    clampPaymentPage()
    ElMessage.success('已确认收款')
    // 确认后账单已缴金额变化，后台刷新账单列表
    loadBills().catch(() => {})
  } catch {
    // 拦截器已提示；409/40901/40902 已统一转为「操作太快了，请稍后再试」
  } finally {
    confirmingId.value = null
  }
}

const rejectDialog = ref(false)
const rejectTarget = ref(null)
const rejectReason = ref('')
const rejecting = ref(false)

function openReject(row) {
  rejectTarget.value = row
  rejectReason.value = ''
  rejectDialog.value = true
}

async function submitReject() {
  if (!rejectReason.value.trim()) {
    ElMessage.warning('请填写驳回原因')
    return
  }
  if (rejecting.value || !rejectTarget.value) return
  rejecting.value = true
  try {
    await rejectPayment(rejectTarget.value.id, rejectReason.value.trim())
    const rejectedId = rejectTarget.value.id
    pendingPayments.value = pendingPayments.value.filter((item) => item.id !== rejectedId)
    clampPaymentPage()
    ElMessage.success('已驳回')
    rejectDialog.value = false
  } catch {
    // 拦截器已提示（含重复下单 409 的友好文案）
  } finally {
    rejecting.value = false
  }
}

// ---------------- 一键出账 ----------------
const genDialog = ref(false)
const generating = ref(false)
const genProgress = ref({ done: 0, total: 0 })
const feeItems = ref([])
const genForm = reactive({ period: '' })
const enabledFeeItems = computed(() => feeItems.value.filter((item) => item.enabled !== false))

const resultDialog = ref(false)
const result = reactive({
  period: '',
  success: 0,
  skipped: 0,
  failed: 0,
  feeItemCount: 0
})

function currentMonth() {
  const now = new Date()
  return `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}`
}

async function loadFeeItems() {
  try {
    feeItems.value = await request.get('/admin/fee-items')
  } catch {
    feeItems.value = []
  }
}

async function openGenerate() {
  genForm.period = currentMonth()
  genDialog.value = true
  await loadFeeItems()
}

async function doGenerate() {
  if (!genForm.period) {
    ElMessage.warning('请选择账期')
    return
  }
  if (generating.value) return
  generating.value = true
  try {
    if (!feeItems.value.length) await loadFeeItems()
    const items = enabledFeeItems.value
    if (!items.length) {
      ElMessage.warning('暂无可出账的费用项')
      return
    }
    let success = 0
    let skipped = 0
    let failed = 0
    genProgress.value = { done: 0, total: items.length }
    // 复用既有 /admin/bills/generate（单个费用项），按启用费用项逐个出账并汇总
    for (const item of items) {
      try {
        const r = await request.post('/admin/bills/generate', {
          period: genForm.period,
          feeItemId: item.id
        })
        success += Number(r?.inserted || 0)
        skipped += Number(r?.skipped || 0)
      } catch {
        failed += 1
      } finally {
        genProgress.value = { ...genProgress.value, done: genProgress.value.done + 1 }
      }
    }
    result.period = genForm.period
    result.success = success
    result.skipped = skipped
    result.failed = failed
    result.feeItemCount = items.length
    genDialog.value = false
    resultDialog.value = true
    await loadBills()
    billPage.value = 1
  } finally {
    generating.value = false
  }
}

function onTabChange() {
  if (activeTab.value === 'payments') loadPayments()
  else loadBills()
}

onMounted(async () => {
  await Promise.allSettled([loadUsers(), loadBills(), loadPayments()])
  if (route.query.action === 'generate') {
    activeTab.value = 'bills'
    await openGenerate()
  } else if (route.query.view === 'payments') {
    activeTab.value = 'payments'
  }
})

watch(
  () => route.query.action,
  (action) => {
    if (action === 'generate') {
      activeTab.value = 'bills'
      openGenerate()
    }
  }
)

watch(
  () => route.query.view,
  (view) => {
    if (view === 'payments') activeTab.value = 'payments'
  }
)
</script>

<template>
  <div class="page">
    <div class="page-head">
      <h2 class="page-title">{{ pageTitle }}</h2>
      <p class="page-subtitle">{{ pageSubtitle }}</p>
    </div>

    <el-tabs v-model="activeTab" class="bill-tabs" @tab-change="onTabChange">
      <el-tab-pane label="待确认流水" name="payments" />
      <el-tab-pane label="账单列表" name="bills" />
    </el-tabs>

    <template v-if="activeTab === 'payments'">
      <ResponsiveTable
        :columns="paymentColumns"
        :data="pagedPayments"
        :loading="paymentsLoading"
        row-key="id"
        :pagination="{ page: paymentPage, pageSize: paymentPageSize, total: pendingPayments.length, pageSizes: [10, 20, 50] }"
        :hide-on-single-page="true"
        empty-text="暂无待确认流水"
        empty-hint="住户缴费后，待确认的支付流水会出现在这里"
        :actions-width="100"
        @page-change="onPaymentPageChange"
      >
        <template #owner="{ row }">{{ payerName(row) }}</template>
        <template #room="{ row }">{{ paymentRoom(row) }}</template>
        <template #channel="{ row }">{{ label(PAYMENT_CHANNEL, row.channel) }}</template>
        <template #actions="{ row }">
          <div class="row-actions">
            <el-button
              link
              type="success"
              :loading="confirmingId === row.id"
              @click="confirmRow(row)"
            >确认</el-button>
            <el-button link type="danger" @click="openReject(row)">驳回</el-button>
          </div>
        </template>
      </ResponsiveTable>
    </template>

    <template v-else>
      <div class="bill-toolbar">
        <span class="bill-count">共 {{ bills.length }} 张账单</span>
        <el-button type="primary" @click="openGenerate">一键出账</el-button>
      </div>
      <ResponsiveTable
        :columns="billColumns"
        :data="pagedBills"
        :loading="billsLoading"
        row-key="id"
        :pagination="{ page: billPage, pageSize: billPageSize, total: bills.length, pageSizes: [10, 20, 50] }"
        :hide-on-single-page="true"
        empty-text="暂无账单"
        empty-hint="可点击「一键出账」为当前账期生成账单"
        @page-change="onBillPageChange"
      >
        <template #billRoom="{ row }">{{ billRoom(row) }}</template>
        <template #billFee="{ row }">{{ billFee(row) }}</template>
        <template #billStatus="{ row }">
          <StatusBadge module="BILL" :status="row.status" size="sm" />
        </template>
      </ResponsiveTable>
    </template>

    <!-- 一键出账：选账期 → 确认 -->
    <ResponsiveSheet v-model="genDialog" title="一键出账" width="420px" drawer-size="56%">
      <el-form label-position="top">
        <el-form-item label="账期" required>
          <ResponsiveDatePicker
            v-model="genForm.period"
            type="month"
            value-format="YYYY-MM"
            placeholder="选择账期"
          />
        </el-form-item>
      </el-form>
      <p class="dialog-hint">将为该账期下的 {{ enabledFeeItems.length }} 个启用费用项生成账单。</p>
      <div v-if="generating" class="batch-progress">
        <div class="batch-progress__label">出账进度 {{ genProgress.done }} / {{ genProgress.total }}</div>
        <el-progress :percentage="genProgress.total ? Math.round((genProgress.done / genProgress.total) * 100) : 0" :show-text="false" :stroke-width="6" />
      </div>
      <template #footer>
        <el-button @click="genDialog = false">取消</el-button>
        <el-button type="primary" :loading="generating" @click="doGenerate">确认出账</el-button>
      </template>
    </ResponsiveSheet>

    <!-- 出账结果汇总 -->
    <ResponsiveSheet v-model="resultDialog" title="出账结果" width="420px" drawer-size="56%">
      <p class="result-period">账期 {{ result.period }}</p>
      <div class="result-stats">
        <div class="result-stat result-stat--success">
          <span>成功</span>
          <strong>{{ result.success }}</strong>
        </div>
        <div class="result-stat result-stat--skipped">
          <span>跳过</span>
          <strong>{{ result.skipped }}</strong>
        </div>
        <div class="result-stat result-stat--failed">
          <span>失败</span>
          <strong>{{ result.failed }}</strong>
        </div>
      </div>
      <p class="result-hint">
        共处理 {{ result.feeItemCount }} 个费用项；成功/跳过为账单张数，失败为出账失败的费用项数。
      </p>
      <template #footer>
        <el-button type="primary" @click="resultDialog = false">知道了</el-button>
      </template>
    </ResponsiveSheet>

    <!-- 驳回弹窗：原因必填 -->
    <ResponsiveSheet v-model="rejectDialog" title="驳回缴费" width="420px" drawer-size="60%">
      <div v-if="rejectTarget" class="dialog-target">
        流水 #{{ rejectTarget.id }} · {{ paymentRoom(rejectTarget) }} · {{ formatMoney(rejectTarget.amountFen) }}
      </div>
      <el-alert
        v-if="rejectTarget"
        type="warning"
        :closable="false"
        show-icon
        style="margin-bottom: 12px"
        :title="DANGER_CONFIRM.rejectPayment(formatMoney(rejectTarget.amountFen))"
      />
      <el-form label-position="top">
        <el-form-item label="驳回原因" required>
          <el-input
            v-model="rejectReason"
            type="textarea"
            :rows="3"
            maxlength="200"
            show-word-limit
            placeholder="请填写驳回原因"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="rejectDialog = false">取消</el-button>
        <el-button type="danger" :loading="rejecting" @click="submitReject">确认驳回</el-button>
      </template>
    </ResponsiveSheet>
  </div>
</template>

<style scoped>
.batch-progress { margin: var(--pms-spacing-8) 0 var(--pms-spacing-12); padding: var(--pms-spacing-8) var(--pms-spacing-12); background: var(--pms-color-surface-muted); border-radius: var(--pms-radius-md); }
.batch-progress__label { margin-bottom: var(--pms-spacing-4); color: var(--pms-color-text-secondary); font-size: var(--pms-font-size-12); }
.page {
  display: flex;
  flex-direction: column;
  gap: var(--pms-spacing-16);
  width: 100%;
  max-width: 1180px;
  margin: 0 auto;
}
.bill-tabs {
  margin-bottom: calc(-1 * var(--pms-spacing-8));
}
.bill-tabs :deep(.el-tabs__header) {
  margin-bottom: var(--pms-spacing-8);
}
.bill-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--pms-spacing-12);
  flex-wrap: wrap;
}
.bill-count {
  color: var(--pms-color-text-muted);
  font-size: var(--pms-font-size-12);
}
.row-actions {
  display: inline-flex;
  align-items: center;
  gap: var(--pms-spacing-4);
  flex-wrap: wrap;
}
.row-actions :deep(.el-button) {
  padding: 0;
  height: auto;
}
.dialog-target {
  margin-bottom: var(--pms-spacing-12);
  padding: var(--pms-spacing-8) var(--pms-spacing-12);
  border-radius: var(--pms-radius-md);
  background: var(--pms-color-surface-muted);
  color: var(--pms-color-text-secondary);
  font-size: var(--pms-font-size-12);
  line-height: 1.5;
  word-break: break-word;
}
.dialog-hint,
.result-hint {
  margin: var(--pms-spacing-8) 0 0;
  color: var(--pms-color-text-muted);
  font-size: var(--pms-font-size-12);
  line-height: 1.6;
}
.result-period {
  margin: 0 0 var(--pms-spacing-12);
  color: var(--pms-color-text-secondary);
  font-size: var(--pms-font-size-14);
}
.result-stats {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: var(--pms-spacing-12);
}
.result-stat {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: var(--pms-spacing-4);
  padding: var(--pms-spacing-12);
  border-radius: var(--pms-radius-md);
  background: var(--pms-color-surface-muted);
  color: var(--pms-color-text-secondary);
  font-size: var(--pms-font-size-12);
}
.result-stat strong {
  color: var(--pms-color-text);
  font-size: var(--pms-font-size-24);
  font-weight: var(--pms-font-weight-bold);
  line-height: 1.1;
}
.result-stat--success strong { color: var(--pms-color-success); }
.result-stat--skipped strong { color: var(--pms-color-warning); }
.result-stat--failed strong { color: var(--pms-color-danger); }

@media (max-width: 767.98px) {
  .page { max-width: none; }
}
</style>

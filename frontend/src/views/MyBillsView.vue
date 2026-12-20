<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import { myBills, myPaymentsAll, payBill } from '@/api/bill'
import { isBillUnpaid } from '@/config/statusMap'
import { formatMoney } from '@/utils/format'
import { PAYMENT_CHANNEL, label } from '@/utils/labels'
import ResponsiveSheet from '@/components/ResponsiveSheet.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import EmptyState from '@/components/EmptyState.vue'

const route = useRoute()
const loading = ref(false)
const list = ref([])
const refundByBill = ref({})
const activeTab = ref('current')

const PAY_METHODS = ['WECHAT', 'ALIPAY', 'CASH']

const currentList = computed(() => list.value.filter((bill) => bill.status !== 'PAID'))
const historyList = computed(() => list.value.filter((bill) => bill.status === 'PAID'))
const visibleList = computed(() => (activeTab.value === 'history' ? historyList.value : currentList.value))
const payableCurrentList = computed(() => currentList.value.filter((bill) => isBillUnpaid(bill.status)))
const totalDueFen = computed(() =>
  payableCurrentList.value.reduce(
    (sum, bill) => sum + Math.max(Number(bill.amountFen || 0) - Number(bill.paidFen || 0), 0),
    0
  )
)
const emptyText = computed(() => '暂无账单')
const emptyGuide = computed(() => (
  activeTab.value === 'history'
    ? '还没有历史账单，缴费完成后会在这里保留记录。'
    : '当前没有待缴账单，物业出账后会在这里提醒你。'
))
const filteredEmpty = computed(() => list.value.length > 0 && visibleList.value.length === 0)
const emptyActionText = computed(() => (activeTab.value === 'history' ? '查看待缴账单' : '查看历史账单'))

function clearFilters() {
  activeTab.value = activeTab.value === 'history' ? 'current' : 'history'
}

function useEmptyAction() {
  clearFilters()
}

function payable(row) {
  return isBillUnpaid(row.status)
}

function remainingFen(row) {
  return Math.max(Number(row?.amountFen || 0) - Number(row?.paidFen || 0), 0)
}

function refundOf(row) {
  return refundByBill.value?.[row?.id] || null
}

/** 部分缴纳、退款只给一句住户能看懂的说明，不暴露状态码/渠道码。 */
function billNote(row) {
  const notes = []
  if (row.status === 'PARTIAL') {
    notes.push(`已缴 ${formatMoney(row.paidFen)}，还差 ${formatMoney(remainingFen(row))}`)
  }
  const refund = refundOf(row)
  if (refund?.status === 'REFUNDED') {
    notes.push(`一笔 ${formatMoney(refund.amountFen)} 的退款已原路退回`)
  } else if (refund?.status === 'REFUNDING') {
    notes.push(`一笔 ${formatMoney(refund.amountFen)} 的退款正在处理中`)
  }
  if (!notes.length) return ''
  if (row.status === 'PARTIAL') {
    return `${notes.join('；')}，请尽快补缴剩余部分。`
  }
  if (refund?.status === 'REFUNDING') return `${notes.join('；')}，请留意到账通知。`
  if (row.status === 'PAID') return `${notes.join('；')}。`
  return `${notes.join('；')}；如账单仍待缴，请重新缴费。`
}

async function load() {
  loading.value = true
  try {
    const [bills, payments] = await Promise.all([
      myBills(),
      myPaymentsAll().catch(() => [])
    ])
    list.value = Array.isArray(bills) ? bills : []
    const refunds = {}
    for (const payment of payments || []) {
      if (!payment?.billId) continue
      if (payment.status !== 'REFUNDED' && payment.status !== 'REFUNDING') continue
      // 流水按最新优先，保留该账单最新一笔退款记录
      if (!refunds[payment.billId]) {
        refunds[payment.billId] = {
          status: payment.status,
          amountFen: Number(payment.amountFen || 0)
        }
      }
    }
    refundByBill.value = refunds
  } finally {
    loading.value = false
  }
}

// 缴费方式选择
const payDialog = ref(false)
const payTarget = ref(null)
const payChannel = ref('WECHAT')
const paying = ref(false)

function openPay(row) {
  if (!payable(row)) return
  payTarget.value = row
  payChannel.value = 'WECHAT'
  payDialog.value = true
}

async function confirmPay() {
  if (paying.value || !payTarget.value) return
  paying.value = true
  try {
    await payBill(payTarget.value.id, payChannel.value)
    ElMessage.success('缴费成功')
    payDialog.value = false
    await load()
  } finally {
    paying.value = false
  }
}

function openBillFromQuery() {
  const billId = Number(route.query.billId)
  if (!Number.isFinite(billId) || billId <= 0) return
  const target = list.value.find((bill) => Number(bill.id) === billId)
  if (!target) return
  if (target.status === 'PAID') {
    activeTab.value = 'history'
    return
  }
  activeTab.value = 'current'
  if (payable(target)) openPay(target)
}

onMounted(async () => {
  await load()
  openBillFromQuery()
})
</script>

<template>
  <div class="page">
    <div class="page-head">
      <h2 class="page-title">我的账单</h2>
      <p class="page-subtitle">查看待缴账单与历史缴费记录</p>
    </div>

    <section class="due-summary" aria-label="待缴总额">
      <div class="due-summary__label">待缴总额</div>
      <div class="due-summary__amount">{{ formatMoney(totalDueFen) }}</div>
      <div class="due-summary__hint">共 {{ payableCurrentList.length }} 笔待缴账单</div>
    </section>

    <el-tabs v-model="activeTab" class="bill-tabs">
      <el-tab-pane label="待缴账单" name="current" />
      <el-tab-pane label="历史账单" name="history" />
    </el-tabs>

    <div v-loading="loading" class="bill-list">
      <EmptyState
        v-if="!loading && !visibleList.length"
        :title="emptyText"
        :description="emptyGuide"
        :filtered="filteredEmpty"
        :action-text="emptyActionText"
        :image-size="76"
        @action="useEmptyAction"
        @clear="clearFilters"
      />
      <article
        v-for="row in visibleList"
        :key="row.id"
        class="bill-card"
        :class="{ 'is-overdue': row.status === 'OVERDUE' }"
      >
        <div class="bill-card__top">
          <div class="bill-card__title">
            <h3 class="bill-card__name">{{ row.feeName || '费用' }}</h3>
            <span class="bill-card__period">账期 {{ row.period }}</span>
          </div>
          <div class="bill-card__amount">{{ formatMoney(row.amountFen) }}</div>
        </div>

        <div class="bill-card__bottom">
          <div class="bill-card__state">
            <StatusBadge module="BILL" :status="row.status" audience="resident" size="sm" />
            <span v-if="row.status === 'OVERDUE'" class="bill-card__urgent">尽快缴纳</span>
          </div>
          <el-button
            v-if="activeTab === 'current' && payable(row)"
            type="primary"
            size="small"
            class="bill-card__pay"
            @click="openPay(row)"
          >去缴费</el-button>
        </div>

        <p v-if="billNote(row)" class="bill-card__note">{{ billNote(row) }}</p>
      </article>
    </div>

    <!-- 选择支付方式：手机底部抽屉 / PC 居中弹窗 -->
    <ResponsiveSheet v-model="payDialog" title="选择支付方式" width="420px" drawer-size="64%">
      <template v-if="payTarget">
        <div class="pay-target">
          <div class="pay-target__main">
            <strong>{{ payTarget.feeName || '费用' }}</strong>
            <span>账期 {{ payTarget.period }}</span>
          </div>
          <div class="pay-target__amount">{{ formatMoney(remainingFen(payTarget)) }}</div>
        </div>

        <div class="pay-methods" role="radiogroup" aria-label="支付方式">
          <button
            v-for="method in PAY_METHODS"
            :key="method"
            type="button"
            role="radio"
            :aria-checked="payChannel === method"
            class="pay-method"
            :class="{ 'is-active': payChannel === method }"
            @click="payChannel = method"
          >
            <span class="pay-method__radio" aria-hidden="true" />
            {{ label(PAYMENT_CHANNEL, method) }}
          </button>
        </div>
        <p class="pay-hint">选择支付方式后确认缴费即可</p>
      </template>
      <template #footer>
        <el-button @click="payDialog = false">取消</el-button>
        <el-button type="primary" :loading="paying" @click="confirmPay">确认缴费</el-button>
      </template>
    </ResponsiveSheet>
  </div>
</template>

<style scoped>
.page {
  display: flex;
  flex-direction: column;
  gap: var(--pms-spacing-16);
  width: 100%;
  max-width: 720px;
  margin: 0 auto;
}
.due-summary {
  display: flex;
  flex-direction: column;
  gap: var(--pms-spacing-4);
  padding: var(--pms-spacing-24);
  border: 1px solid var(--pms-color-primary-border);
  border-radius: var(--pms-radius-lg);
  background: linear-gradient(135deg, var(--pms-color-primary-soft), var(--pms-color-surface));
}
.due-summary__label {
  color: var(--pms-color-text-secondary);
  font-size: var(--pms-font-size-14);
  font-weight: var(--pms-font-weight-medium);
}
.due-summary__amount {
  color: var(--pms-color-text);
  font-size: 40px;
  font-weight: var(--pms-font-weight-bold);
  line-height: 1.15;
  letter-spacing: -0.5px;
  word-break: break-all;
}
.due-summary__hint {
  color: var(--pms-color-text-muted);
  font-size: var(--pms-font-size-12);
}
.bill-tabs {
  margin-bottom: calc(-1 * var(--pms-spacing-8));
}
.bill-tabs :deep(.el-tabs__header) {
  margin-bottom: var(--pms-spacing-8);
}
.bill-list {
  display: flex;
  flex-direction: column;
  gap: var(--pms-spacing-12);
  min-height: 140px;
}
.bill-card {
  display: flex;
  flex-direction: column;
  gap: var(--pms-spacing-12);
  padding: var(--pms-spacing-16);
  border: 1px solid var(--pms-color-border);
  border-radius: var(--pms-radius-lg);
  background: var(--pms-color-surface);
  box-shadow: var(--pms-shadow-sm);
}
.bill-card.is-overdue {
  border-color: var(--pms-color-danger-border);
  background: linear-gradient(90deg, var(--pms-color-danger-soft), var(--pms-color-surface) 42%);
}
.bill-card__top {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: var(--pms-spacing-12);
}
.bill-card__title {
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: var(--pms-spacing-4);
}
.bill-card__name {
  margin: 0;
  color: var(--pms-color-text);
  font-size: var(--pms-font-size-16);
  font-weight: var(--pms-font-weight-semibold);
}
.bill-card__period {
  color: var(--pms-color-text-muted);
  font-size: var(--pms-font-size-12);
}
.bill-card__amount {
  flex: 0 0 auto;
  color: var(--pms-color-text);
  font-size: var(--pms-font-size-20);
  font-weight: var(--pms-font-weight-bold);
  white-space: nowrap;
}
.bill-card__bottom {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--pms-spacing-8);
  flex-wrap: wrap;
}
.bill-card__state {
  display: flex;
  align-items: center;
  gap: var(--pms-spacing-8);
  flex-wrap: wrap;
}
.bill-card__urgent {
  color: var(--pms-color-danger);
  font-size: var(--pms-font-size-12);
  font-weight: var(--pms-font-weight-semibold);
}
.bill-card__note {
  margin: 0;
  padding: var(--pms-spacing-8) var(--pms-spacing-12);
  border-radius: var(--pms-radius-md);
  background: var(--pms-color-surface-muted);
  color: var(--pms-color-text-secondary);
  font-size: var(--pms-font-size-12);
  line-height: 1.5;
}
.pay-target {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--pms-spacing-12);
  padding: var(--pms-spacing-12);
  border-radius: var(--pms-radius-md);
  background: var(--pms-color-surface-muted);
}
.pay-target__main {
  display: flex;
  flex-direction: column;
  gap: var(--pms-spacing-4);
  min-width: 0;
  color: var(--pms-color-text);
  font-size: var(--pms-font-size-14);
}
.pay-target__main span {
  color: var(--pms-color-text-muted);
  font-size: var(--pms-font-size-12);
}
.pay-target__amount {
  color: var(--pms-color-text);
  font-size: var(--pms-font-size-20);
  font-weight: var(--pms-font-weight-bold);
  white-space: nowrap;
}
.pay-methods {
  display: flex;
  flex-direction: column;
  gap: var(--pms-spacing-8);
  margin-top: var(--pms-spacing-16);
}
.pay-method {
  display: flex;
  align-items: center;
  gap: var(--pms-spacing-8);
  width: 100%;
  min-height: 44px;
  padding: 0 var(--pms-spacing-12);
  border: 1px solid var(--pms-color-border);
  border-radius: var(--pms-radius-md);
  background: var(--pms-color-surface);
  color: var(--pms-color-text);
  font-size: var(--pms-font-size-14);
  text-align: left;
  cursor: pointer;
  transition: border-color var(--pms-transition-fast), background var(--pms-transition-fast);
}
.pay-method:hover {
  border-color: var(--pms-color-primary-border);
}
.pay-method.is-active {
  border-color: var(--pms-color-primary);
  background: var(--pms-color-primary-soft);
  color: var(--pms-color-primary);
  font-weight: var(--pms-font-weight-medium);
}
.pay-method__radio {
  width: 14px;
  height: 14px;
  border: 2px solid var(--pms-color-border);
  border-radius: 50%;
  background: var(--pms-color-surface);
  flex: 0 0 auto;
}
.pay-method.is-active .pay-method__radio {
  border-color: var(--pms-color-primary);
  box-shadow: inset 0 0 0 3px var(--pms-color-surface);
  background: var(--pms-color-primary);
}
.pay-hint {
  margin: var(--pms-spacing-12) 0 0;
  color: var(--pms-color-text-muted);
  font-size: var(--pms-font-size-12);
}

@media (max-width: 767.98px) {
  .page { max-width: none; }
  .due-summary { padding: var(--pms-spacing-16); }
  .due-summary__amount { font-size: 34px; }
}
</style>

<script setup>
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { pendingOrders, sellerPaymentsAll } from '@/api/admin'
import { adminVisitors } from '@/api/visitor'
import { listTasks } from '@/api/inspection'
import { dashboardOverview } from '@/api/dashboard'
import { formatMoney } from '@/utils/format'
import { buildWorkbenchLinks, localDateText } from '@/config/workbenchLinks'
import WorkbenchTaskCard from '@/components/WorkbenchTaskCard.vue'

const router = useRouter()
const loading = ref(false)
const cards = ref([])
const today = localDateText()
const links = buildWorkbenchLinks()

function toNumber(value) {
  const n = Number(value)
  return Number.isFinite(n) ? n : 0
}

async function countPendingPayments() {
  const payments = await sellerPaymentsAll()
  return payments.filter((p) => p.status === 'SUCCESS').length
}

async function countTodayInspectionTasks() {
  const pageSize = 50
  let page = 1
  const all = []
  while (page <= 50) {
    const data = await listTasks({ status: 'PENDING', page, pageSize })
    const rows = data.list || []
    all.push(...rows)
    if (all.length >= toNumber(data.total) || rows.length === 0) break
    page += 1
  }
  return all.filter((task) => String(task.planned_at || '').slice(0, 10) === today).length
}

async function load() {
  loading.value = true
  try {
    const [ordersRes, paymentsRes, visitorsRes, inspectionsRes, arrearsRes] = await Promise.allSettled([
      pendingOrders(1, 1),
      countPendingPayments(),
      adminVisitors({ status: 'REGISTERED', page: 1, pageSize: 1 }),
      countTodayInspectionTasks(),
      dashboardOverview()
    ])

    const next = []

    const orderCount = ordersRes.status === 'fulfilled'
      ? toNumber(ordersRes.value?.total ?? ordersRes.value?.list?.length)
      : 0
    if (orderCount > 0) {
      next.push({
        key: 'orders',
        title: '待派单工单',
        value: orderCount,
        unit: '单',
        desc: '等待派单处理',
        icon: 'wrench',
        tone: 'primary',
        action: '去处理'
      })
    }

    const paymentCount = paymentsRes.status === 'fulfilled' ? toNumber(paymentsRes.value) : 0
    if (paymentCount > 0) {
      next.push({
        key: 'payments',
        title: '待确认支付流水',
        value: paymentCount,
        unit: '笔',
        desc: '等待确认收款',
        icon: 'receipt',
        tone: 'success',
        action: '去处理'
      })
    }

    const visitorCount = visitorsRes.status === 'fulfilled'
      ? toNumber(visitorsRes.value?.total ?? visitorsRes.value?.list?.length)
      : 0
    if (visitorCount > 0) {
      next.push({
        key: 'visitors',
        title: '待审核访客',
        value: visitorCount,
        unit: '条',
        desc: '等待审核预约',
        icon: 'users',
        tone: 'warning',
        action: '去处理'
      })
    }

    const inspectionCount = inspectionsRes.status === 'fulfilled' ? toNumber(inspectionsRes.value) : 0
    if (inspectionCount > 0) {
      next.push({
        key: 'inspections',
        title: '今日巡检待办',
        value: inspectionCount,
        unit: '项',
        desc: `计划日期：${today}`,
        icon: 'clipboard',
        tone: 'warning',
        action: '去处理'
      })
    }

    const summary = arrearsRes.status === 'fulfilled' ? (arrearsRes.value?.summary || {}) : {}
    const arrearsHouses = toNumber(summary.arrearsHouses)
    const arrearsFen = toNumber(summary.arrearsTotalFen)
    if (arrearsHouses > 0 || arrearsFen > 0) {
      next.push({
        key: 'arrears',
        title: '欠费户数与金额',
        value: arrearsHouses,
        unit: '户',
        desc: `共 ${formatMoney(arrearsFen)}`,
        icon: 'wallet',
        tone: 'danger',
        action: '去看报表'
      })
    }

    cards.value = next.slice(0, 6)
  } finally {
    loading.value = false
  }
}

function openTask(task) {
  const to = links[task.key]
  if (to) router.push(to)
}

onMounted(load)
</script>

<template>
  <div class="workbench-page">
    <div class="page-head">
      <h2 class="page-title">工作台</h2>
      <p class="page-subtitle">今天要处理的事（{{ today }}）</p>
    </div>

    <div class="workbench-body" :aria-busy="loading">
      <div v-if="loading" class="task-grid" aria-label="加载中">
        <div v-for="i in 4" :key="i" class="task-card task-card--skeleton">
          <el-skeleton animated :rows="3" />
        </div>
      </div>
      <div v-else-if="cards.length" class="task-grid">
        <WorkbenchTaskCard
          v-for="card in cards"
          :key="card.key"
          :task="card"
          @open="openTask"
        />
      </div>
      <div v-else class="workbench-empty">
        <p class="workbench-empty__title">今日暂无待办</p>
        <p class="workbench-empty__hint">有新的待处理事项会出现在这里</p>
      </div>
    </div>
  </div>
</template>

<style scoped>
.workbench-page {
  display: flex;
  flex-direction: column;
  gap: var(--pms-spacing-16);
  width: 100%;
  max-width: 1120px;
  margin: 0 auto;
}
.workbench-body {
  min-height: 180px;
}
.task-card--skeleton {
  min-height: 128px;
  padding: var(--pms-spacing-16);
  border: 1px solid var(--pms-color-border);
  border-radius: var(--pms-radius-lg);
  background: var(--pms-color-surface);
  cursor: default;
  pointer-events: none;
  box-shadow: none;
}
.task-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(260px, 1fr));
  gap: var(--pms-spacing-12);
}
.workbench-empty {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: var(--pms-spacing-8);
  min-height: 220px;
  padding: var(--pms-spacing-24);
  border: 1px dashed var(--pms-color-border);
  border-radius: var(--pms-radius-lg);
  background: var(--pms-color-surface);
}
.workbench-empty__title {
  margin: 0;
  color: var(--pms-color-text-secondary);
  font-size: var(--pms-font-size-16);
  font-weight: var(--pms-font-weight-semibold);
}
.workbench-empty__hint {
  margin: 0;
  color: var(--pms-color-text-muted);
  font-size: var(--pms-font-size-14);
}

@media (max-width: 767.98px) {
  .workbench-page {
    max-width: none;
  }
  .task-grid {
    grid-template-columns: 1fr;
  }
}
</style>

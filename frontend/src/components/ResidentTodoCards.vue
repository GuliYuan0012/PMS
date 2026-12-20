<script setup>
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { myBills } from '@/api/bill'
import { listRepairOrders } from '@/api/repair'
import { unreadNotificationCount } from '@/api/notification'
import { isBillUnpaid, statusLabel } from '@/config/statusMap'
import { formatMoney } from '@/utils/format'
import AppIcon from '@/components/AppIcon.vue'

/**
 * 住户首页顶部待办卡片：现在需要你做什么。
 * 数据全部来自现有接口聚合；只渲染有数据的卡片（最多 3 张），无数据时显示「暂无待办」。
 */
const router = useRouter()
const loading = ref(false)
const cards = ref([])

function outstandingFen(bill) {
  return Math.max(0, (Number(bill.amountFen) || 0) - (Number(bill.paidFen) || 0))
}

async function load() {
  loading.value = true
  try {
    const [billsRes, ordersRes, unreadRes] = await Promise.allSettled([
      myBills(),
      listRepairOrders({ page: 1, pageSize: 1, sort: 'latest' }),
      unreadNotificationCount()
    ])

    const next = []

    // 1) 未缴账单
    if (billsRes.status === 'fulfilled') {
      const bills = Array.isArray(billsRes.value) ? billsRes.value : (billsRes.value?.list || [])
      const unpaid = bills.filter((b) => isBillUnpaid(b.status))
      if (unpaid.length > 0) {
        const total = unpaid.reduce((sum, b) => sum + outstandingFen(b), 0)
        next.push({
          key: 'bills',
          icon: 'receipt',
          title: `有 ${unpaid.length} 笔账单待缴，共 ${formatMoney(total)}`,
          action: '去缴费',
          path: '/my/bills'
        })
      }
    }

    // 2) 进行中工单（沿用住户端状态映射，如 IN_PROGRESS → 维修中）
    if (ordersRes.status === 'fulfilled') {
      const data = ordersRes.value || {}
      const active = (data.list || [])[0]
      const total = data.total ?? (data.list || []).length
      if (total > 0 || active) {
        next.push({
          key: 'repair',
          icon: 'wrench',
          // 产品口径：有进行中（未结束）工单时统一展示「报修进度：维修中」
          title: `报修进度：${statusLabel('REPAIR_ORDER', 'IN_PROGRESS', 'resident')}`,
          action: '查看',
          path: '/my/repairs'
        })
      }
    }

    // 3) 未读消息
    if (unreadRes.status === 'fulfilled') {
      const count = unreadRes.value?.count || 0
      if (count > 0) {
        next.push({
          key: 'messages',
          icon: 'bell',
          title: `${count} 条新消息`,
          action: '',
          ariaLabel: '查看消息',
          path: '/messages'
        })
      }
    }

    cards.value = next.slice(0, 3)
  } finally {
    loading.value = false
  }
}

function go(path) {
  router.push(path)
}

onMounted(load)
</script>

<template>
  <section class="todo-section" aria-labelledby="resident-todo-heading">
    <h3 id="resident-todo-heading" class="section-title">现在需要你做什么</h3>

    <p v-if="loading" class="state-text">正在查看待办…</p>

    <div v-else-if="cards.length" class="todo-cards">
      <article
        v-for="card in cards"
        :key="card.key"
        class="todo-card"
        :class="`todo-card--${card.key}`"
      >
        <span class="todo-card__icon" aria-hidden="true">
          <AppIcon :name="card.icon" :size="20" />
        </span>
        <p class="todo-card__title">{{ card.title }}</p>
        <button
          type="button"
          class="todo-card__action"
          :class="{ 'todo-card__action--icon': !card.action }"
          :aria-label="card.action || card.ariaLabel || card.title"
          @click="go(card.path)"
        >
          <template v-if="card.action">{{ card.action }}</template>
          <AppIcon v-else name="chevron-right" :size="18" />
        </button>
      </article>
    </div>

    <div v-else class="todo-empty">
      <p class="todo-empty__title">暂无待办</p>
      <div class="todo-empty__actions">
        <button type="button" class="empty-action" @click="go('/my/repairs/new')">去报修</button>
        <button type="button" class="empty-action empty-action--primary" @click="go('/my/bills')">去缴费</button>
      </div>
    </div>
  </section>
</template>

<style scoped>
.todo-section {
  display: flex;
  flex-direction: column;
  gap: var(--pms-spacing-8);
}
.section-title {
  margin: 0;
  font-size: var(--pms-font-size-16);
  font-weight: var(--pms-font-weight-semibold);
  color: var(--pms-color-text);
}
.state-text {
  margin: 0;
  padding: var(--pms-spacing-12) 0;
  color: var(--pms-color-text-muted);
  font-size: var(--pms-font-size-14);
}
.todo-cards {
  display: flex;
  flex-direction: column;
  gap: var(--pms-spacing-8);
}
.todo-card {
  display: flex;
  align-items: center;
  gap: var(--pms-spacing-12);
  padding: var(--pms-spacing-12) var(--pms-spacing-16);
  border: 1px solid var(--pms-color-border);
  border-radius: var(--pms-radius-lg);
  background: var(--pms-color-surface);
  box-shadow: var(--pms-shadow-sm);
}
.todo-card__icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 36px;
  height: 36px;
  flex: 0 0 auto;
  border-radius: var(--pms-radius-md);
  color: var(--pms-color-primary);
  background: var(--pms-color-primary-soft);
}
.todo-card--messages .todo-card__icon {
  color: var(--pms-color-warning);
  background: var(--pms-color-warning-soft);
}
.todo-card--bills .todo-card__icon {
  color: var(--pms-color-success);
  background: var(--pms-color-success-soft);
}
.todo-card__title {
  min-width: 0;
  flex: 1;
  margin: 0;
  color: var(--pms-color-text);
  font-size: var(--pms-font-size-14);
  font-weight: var(--pms-font-weight-medium);
  line-height: 1.5;
}
.todo-card__action {
  flex: 0 0 auto;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 2px;
  min-height: 36px;
  padding: 8px 0;
  border: 0;
  background: transparent;
  color: var(--pms-color-primary);
  font-size: var(--pms-font-size-14);
  font-weight: var(--pms-font-weight-medium);
  cursor: pointer;
  white-space: nowrap;
}
.todo-card__action--icon {
  min-width: 36px;
  min-height: 36px;
  padding: 8px;
  color: var(--pms-color-text-muted);
}
.todo-empty {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--pms-spacing-12);
  flex-wrap: wrap;
  padding: var(--pms-spacing-16);
  border: 1px dashed var(--pms-color-border);
  border-radius: var(--pms-radius-lg);
  background: var(--pms-color-surface);
}
.todo-empty__title {
  margin: 0;
  color: var(--pms-color-text-secondary);
  font-size: var(--pms-font-size-14);
}
.todo-empty__actions {
  display: flex;
  gap: var(--pms-spacing-8);
  flex-wrap: wrap;
}
.empty-action {
  padding: 6px 14px;
  border: 1px solid var(--pms-color-border);
  border-radius: var(--pms-radius-pill);
  background: var(--pms-color-surface);
  color: var(--pms-color-text-secondary);
  font-size: var(--pms-font-size-14);
  cursor: pointer;
}
.empty-action--primary {
  border-color: var(--pms-color-primary);
  background: var(--pms-color-primary);
  color: var(--pms-color-text-inverse);
}
</style>

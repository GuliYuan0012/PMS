<script setup>
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { myBills } from '@/api/bill'
import { reviewableOrders } from '@/api/repair'
import { unreadNotificationCount } from '@/api/notification'
import { myNotices, noticeDetail } from '@/api/notice'
import { isBillUnpaid } from '@/config/statusMap'
import { formatDateTime, formatMoney } from '@/utils/format'
import AppIcon from '@/components/AppIcon.vue'
import ResponsiveSheet from '@/components/ResponsiveSheet.vue'

const router = useRouter()
const loading = ref(false)
const todos = ref([])
const unreadCount = ref(0)
const latestNotice = ref(null)

const noticeVisible = ref(false)
const noticeLoading = ref(false)
const noticeData = ref(null)

function outstandingFen(bill) {
  return Math.max(0, (Number(bill.amountFen) || 0) - (Number(bill.paidFen) || 0))
}

async function load() {
  loading.value = true
  try {
    const [billsRes, reviewsRes, unreadRes, noticesRes] = await Promise.allSettled([
      myBills(),
      reviewableOrders(),
      unreadNotificationCount(),
      myNotices({ page: 1, pageSize: 1 })
    ])

    const items = []
    if (billsRes.status === 'fulfilled') {
      const bills = Array.isArray(billsRes.value) ? billsRes.value : (billsRes.value?.list || [])
      const unpaid = bills.filter((b) => isBillUnpaid(b.status))
      if (unpaid.length) {
        const total = unpaid.reduce((sum, b) => sum + outstandingFen(b), 0)
        items.push({
          key: 'bills',
          icon: 'receipt',
          title: `有 ${unpaid.length} 张账单待缴`,
          desc: `合计 ${formatMoney(total)}`,
          path: '/my/bills'
        })
      }
    }
    if (reviewsRes.status === 'fulfilled') {
      const count = Array.isArray(reviewsRes.value) ? reviewsRes.value.length : 0
      if (count > 0) {
        items.push({
          key: 'reviews',
          icon: 'wrench',
          title: `有 ${count} 条报修待评价`,
          desc: '服务完成后可以评价维修师傅',
          path: '/my/repairs'
        })
      }
    }
    if (unreadRes.status === 'fulfilled') {
      unreadCount.value = unreadRes.value?.count || 0
      if (unreadCount.value > 0) {
        items.push({
          key: 'messages',
          icon: 'bell',
          title: `有 ${unreadCount.value} 条未读消息`,
          desc: '查看账单、报修等业务提醒',
          path: '/messages'
        })
      }
    }
    todos.value = items
    if (noticesRes.status === 'fulfilled') {
      latestNotice.value = (noticesRes.value?.list || [])[0] || null
    }
  } finally {
    loading.value = false
  }
}

function go(path) {
  router.push(path)
}

function goRepair() {
  router.push({ path: '/my/repairs', query: { new: '1' } })
}

function goPay() {
  router.push('/my/bills')
}

async function openNotice() {
  if (!latestNotice.value) return
  noticeVisible.value = true
  noticeLoading.value = true
  noticeData.value = null
  try {
    noticeData.value = await noticeDetail(latestNotice.value.id)
  } finally {
    noticeLoading.value = false
  }
}

onMounted(load)
</script>

<template>
  <div class="home-page">
    <h2 class="page-title home-title">首页</h2>

    <!-- 区块一：待办提醒 -->
    <section class="panel todo-panel" :aria-busy="loading">
      <header class="panel-head">
        <h3 class="panel-title">待办提醒</h3>
        <button type="button" class="text-link" @click="go('/messages')">
          消息中心<span v-if="unreadCount > 0" class="link-count">（{{ unreadCount }}）</span>
        </button>
      </header>
      <ul v-if="todos.length" class="todo-list">
        <li v-for="item in todos" :key="item.key">
          <button type="button" class="todo-item" @click="go(item.path)">
            <span class="todo-icon"><AppIcon :name="item.icon" :size="18" /></span>
            <span class="todo-main">
              <strong>{{ item.title }}</strong>
              <small>{{ item.desc }}</small>
            </span>
            <AppIcon name="chevron-right" :size="16" class="chevron" />
          </button>
        </li>
      </ul>
      <p v-else-if="loading" class="empty">正在查看待办…</p>
      <p v-else class="empty">暂时没有待办事项</p>
    </section>

    <!-- 区块二：两个大按钮 -->
    <section class="quick-actions" aria-label="快捷操作">
      <button type="button" class="quick-action quick-action--repair" @click="goRepair">
        <span class="quick-icon"><AppIcon name="wrench" :size="26" /></span>
        <span class="quick-text">
          <strong>我要报修</strong>
          <small>提交报修并查看进度</small>
        </span>
      </button>
      <button type="button" class="quick-action quick-action--pay" @click="goPay">
        <span class="quick-icon"><AppIcon name="receipt" :size="26" /></span>
        <span class="quick-text">
          <strong>我要缴费</strong>
          <small>查看并缴纳账单</small>
        </span>
      </button>
    </section>

    <!-- 区块三：最新公告一条 -->
    <section class="panel notice-panel">
      <header class="panel-head">
        <h3 class="panel-title">最新公告</h3>
        <button type="button" class="text-link" @click="go('/notices')">全部公告</button>
      </header>
      <button v-if="latestNotice" type="button" class="notice-item" @click="openNotice">
        <span class="notice-dot" aria-hidden="true" />
        <span class="notice-main">
          <strong>{{ latestNotice.title }}</strong>
          <small>{{ formatDateTime(latestNotice.published_at) }}</small>
        </span>
        <AppIcon name="chevron-right" :size="16" class="chevron" />
      </button>
      <p v-else-if="loading" class="empty">正在查看公告…</p>
      <p v-else class="empty">暂无公告</p>
    </section>

    <ResponsiveSheet
      v-model="noticeVisible"
      :title="noticeData?.title || '公告详情'"
      width="560px"
      drawer-size="80%"
    >
      <div v-loading="noticeLoading">
        <p v-if="noticeData" class="notice-meta">{{ formatDateTime(noticeData.published_at) }}</p>
        <div v-if="noticeData" class="notice-content">{{ noticeData.content }}</div>
      </div>
      <template #footer>
        <el-button @click="noticeVisible = false">关闭</el-button>
      </template>
    </ResponsiveSheet>
  </div>
</template>

<style scoped>
.home-page {
  display: flex;
  flex-direction: column;
  gap: var(--pms-spacing-16);
  width: 100%;
  max-width: 820px;
  margin: 0 auto;
}
.home-title {
  margin: 0;
}
.panel {
  padding: var(--pms-spacing-16);
  border: 1px solid var(--pms-color-border);
  border-radius: var(--pms-radius-lg);
  background: var(--pms-color-surface);
  box-shadow: var(--pms-shadow-sm);
}
.panel-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--pms-spacing-8);
  margin-bottom: var(--pms-spacing-12);
}
.panel-title {
  margin: 0;
  font-size: var(--pms-font-size-16);
  font-weight: var(--pms-font-weight-semibold);
  color: var(--pms-color-text);
}
.text-link {
  display: inline-flex;
  align-items: center;
  gap: 2px;
  padding: 4px 0;
  border: 0;
  background: transparent;
  color: var(--pms-color-primary);
  font-size: var(--pms-font-size-14);
  cursor: pointer;
}
.link-count {
  color: var(--pms-color-danger);
  font-weight: var(--pms-font-weight-semibold);
}
.todo-list {
  display: flex;
  flex-direction: column;
  gap: var(--pms-spacing-8);
  margin: 0;
  padding: 0;
  list-style: none;
}
.todo-item,
.notice-item {
  width: 100%;
  display: flex;
  align-items: center;
  gap: var(--pms-spacing-12);
  padding: var(--pms-spacing-12);
  border: 1px solid var(--pms-color-border);
  border-radius: var(--pms-radius-md);
  background: var(--pms-color-bg);
  color: inherit;
  text-align: left;
  cursor: pointer;
  transition: border-color var(--pms-transition-fast), background var(--pms-transition-fast);
}
.todo-item:hover,
.notice-item:hover {
  border-color: var(--pms-color-primary-border);
  background: var(--pms-color-primary-soft);
}
.todo-icon {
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
.todo-main,
.notice-main {
  min-width: 0;
  flex: 1;
  display: flex;
  flex-direction: column;
  gap: 2px;
}
.todo-main strong,
.notice-main strong {
  color: var(--pms-color-text);
  font-size: var(--pms-font-size-14);
  font-weight: var(--pms-font-weight-medium);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.todo-main small,
.notice-main small,
.notice-meta {
  color: var(--pms-color-text-muted);
  font-size: var(--pms-font-size-12);
}
.chevron {
  flex: 0 0 auto;
  color: var(--pms-color-text-muted);
}
.quick-actions {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: var(--pms-spacing-12);
}
.quick-action {
  display: flex;
  align-items: center;
  gap: var(--pms-spacing-12);
  min-height: 96px;
  padding: var(--pms-spacing-16);
  border: 1px solid transparent;
  border-radius: var(--pms-radius-lg);
  cursor: pointer;
  text-align: left;
  transition: transform var(--pms-transition-fast), box-shadow var(--pms-transition-fast);
}
.quick-action:hover {
  transform: translateY(-1px);
  box-shadow: var(--pms-shadow-md);
}
.quick-action--repair {
  color: var(--pms-color-text-inverse);
  background: linear-gradient(135deg, var(--pms-color-primary), var(--pms-color-secondary));
}
.quick-action--pay {
  color: var(--pms-color-success);
  background: var(--pms-color-success-soft);
  border-color: var(--pms-color-success-border);
}
.quick-icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 48px;
  height: 48px;
  flex: 0 0 auto;
  border-radius: 50%;
  background: rgba(255, 255, 255, 0.18);
}
.quick-action--pay .quick-icon {
  background: rgba(255, 255, 255, 0.72);
}
.quick-text {
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 4px;
}
.quick-text strong {
  font-size: var(--pms-font-size-20);
  font-weight: var(--pms-font-weight-bold);
  line-height: 1.25;
}
.quick-text small {
  font-size: var(--pms-font-size-12);
  opacity: 0.92;
}
.notice-item {
  padding: var(--pms-spacing-12);
}
.notice-dot {
  width: 8px;
  height: 8px;
  flex: 0 0 auto;
  border-radius: 50%;
  background: var(--pms-color-warning);
}
.notice-content {
  color: var(--pms-color-text-secondary);
  font-size: var(--pms-font-size-14);
  line-height: 1.8;
  white-space: pre-wrap;
  word-break: break-word;
}
.empty {
  margin: 0;
  padding: var(--pms-spacing-12) 0;
  color: var(--pms-color-text-muted);
  font-size: var(--pms-font-size-14);
  text-align: center;
}

@media (max-width: 767.98px) {
  .home-page {
    max-width: none;
    gap: var(--pms-spacing-12);
  }
  .quick-action {
    min-height: 88px;
    padding: var(--pms-spacing-12);
    gap: var(--pms-spacing-8);
  }
  .quick-icon {
    width: 40px;
    height: 40px;
  }
  .quick-text strong {
    font-size: var(--pms-font-size-16);
  }
  .quick-text small {
    font-size: var(--pms-font-size-12);
  }
}
</style>

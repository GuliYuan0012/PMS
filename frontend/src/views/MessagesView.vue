<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import {
  listNotifications,
  markNotificationRead,
  readAllNotifications
} from '@/api/notification'
import ResponsiveSheet from '@/components/ResponsiveSheet.vue'
import AppIcon from '@/components/AppIcon.vue'
import EmptyState from '@/components/EmptyState.vue'

const router = useRouter()

const TYPES = { BILL: '账单', ORDER: '工单', NOTICE: '公告', SYSTEM: '系统' }
const TYPE_ICONS = { BILL: 'receipt', ORDER: 'wrench', NOTICE: 'megaphone', SYSTEM: 'bell' }
const TYPE_TONES = { BILL: 'warning', ORDER: 'primary', NOTICE: 'success', SYSTEM: 'info' }

const loading = ref(false)
const markingAll = ref(false)
const list = ref([])
const unreadCount = ref(0)
const detail = ref(null)
const detailVisible = ref(false)

function isUnread(row) {
  return row?.is_read === false || row?.is_read === 0 || row?.is_read === '0'
}

function setUnreadCount(count) {
  const value = Number.isFinite(Number(count)) ? Number(count) : 0
  unreadCount.value = value
  window.dispatchEvent(new CustomEvent('pms:unread-changed', { detail: value }))
}

function dateKey(date) {
  const y = date.getFullYear()
  const m = String(date.getMonth() + 1).padStart(2, '0')
  const d = String(date.getDate()).padStart(2, '0')
  return `${y}-${m}-${d}`
}

function messageDay(row) {
  return String(row?.created_at || '').slice(0, 10)
}

const todayKey = dateKey(new Date())
const yesterdayDate = new Date()
yesterdayDate.setDate(yesterdayDate.getDate() - 1)
const yesterdayKey = dateKey(yesterdayDate)

const groups = computed(() => {
  const buckets = [
    { key: 'today', label: '今天', items: [] },
    { key: 'yesterday', label: '昨天', items: [] },
    { key: 'earlier', label: '更早', items: [] }
  ]
  for (const row of list.value) {
    const day = messageDay(row)
    const target = day === todayKey ? buckets[0] : day === yesterdayKey ? buckets[1] : buckets[2]
    target.items.push(row)
  }
  return buckets.filter((group) => group.items.length)
})

function messageTime(row, groupKey) {
  const text = String(row?.created_at || '').replace('T', ' ')
  if (!text) return ''
  if (groupKey === 'today' || groupKey === 'yesterday') return text.slice(11, 16)
  const year = String(new Date().getFullYear())
  return text.startsWith(year) ? text.slice(5, 16) : text.slice(0, 16)
}

function detailTime(row) {
  const text = String(row?.created_at || '').replace('T', ' ')
  return text ? text.slice(0, 16) : ''
}

async function load() {
  loading.value = true
  try {
    // 现有通知接口单页上限 50；分组展示时按页聚合全部消息（不改通知接口）
    const first = await listNotifications({ page: 1, pageSize: 50 })
    const all = [...(first.list || [])]
    const total = Number(first.total || all.length)
    let page = 2
    while (all.length < total && page <= 20) {
      const data = await listNotifications({ page, pageSize: 50 })
      const rows = data.list || []
      if (!rows.length) break
      all.push(...rows)
      page += 1
    }
    list.value = all
    setUnreadCount(first.unreadCount ?? 0)
  } finally {
    loading.value = false
  }
}

async function openDetail(row) {
  detail.value = row
  detailVisible.value = true
  if (!isUnread(row)) return
  try {
    const result = await markNotificationRead(row.id)
    row.is_read = true
    setUnreadCount(result?.unreadCount ?? Math.max(unreadCount.value - 1, 0))
  } catch {
    // 拦截器已提示
  }
}

async function markAllRead() {
  if (markingAll.value) return
  markingAll.value = true
  try {
    const markedCount = list.value.filter((row) => isUnread(row)).length
    const result = await readAllNotifications()
    list.value.forEach((row) => { row.is_read = true })
    setUnreadCount(result?.unreadCount ?? 0)
    ElMessage.success(markedCount ? `已全部标为已读（共 ${markedCount} 条）` : '已全部标为已读')
  } finally {
    markingAll.value = false
  }
}

function goDetailAction() {
  const target = detail.value
  if (!target) return
  detailVisible.value = false
  if (target.type === 'BILL') {
    router.push({
      path: '/my/bills',
      query: target.biz_id ? { billId: target.biz_id } : {}
    })
  } else if (target.type === 'ORDER') {
    router.push({
      path: '/orders',
      query: target.biz_id ? { progressId: target.biz_id } : {}
    })
  }
}

onMounted(load)
</script>

<template>
  <div class="page">
    <div class="page-head page-head--row">
      <div>
        <h2 class="page-title">消息中心</h2>
        <p class="page-subtitle">账单、工单、公告与系统提醒</p>
      </div>
      <el-button type="primary" plain :loading="markingAll" @click="markAllRead">全部已读</el-button>
    </div>

    <div v-loading="loading" class="message-wrap">
      <EmptyState
        v-if="!loading && !list.length"
        title="暂无消息"
        description="账单、工单和公告提醒会出现在这里，有新提醒时会第一时间显示。"
        action-text="返回首页"
        :image-size="80"
        @action="router.push('/home')"
      />
      <section v-for="group in groups" :key="group.key" class="message-group">
        <h3 class="message-group__title">{{ group.label }}</h3>
        <div class="message-list">
          <button
            v-for="row in group.items"
            :key="row.id"
            type="button"
            class="message-row"
            :class="{ 'is-read': !isUnread(row) }"
            :aria-label="`${TYPES[row.type] || '消息'}：${row.title}`"
            @click="openDetail(row)"
          >
            <span
              class="message-row__icon"
              :class="`is-${TYPE_TONES[row.type] || 'info'}`"
              aria-hidden="true"
            >
              <AppIcon :name="TYPE_ICONS[row.type] || 'bell'" :size="20" />
            </span>
            <span class="message-row__title">{{ row.title }}</span>
            <span class="message-row__time">{{ messageTime(row, group.key) }}</span>
            <span v-if="isUnread(row)" class="message-row__dot" aria-label="未读" />
          </button>
        </div>
      </section>
    </div>

    <ResponsiveSheet
      v-model="detailVisible"
      :title="detail?.title || '消息详情'"
      width="520px"
      drawer-size="74%"
    >
      <template v-if="detail">
        <p class="detail-meta">{{ TYPES[detail.type] || '消息' }} · {{ detailTime(detail) }}</p>
        <div class="detail-content">{{ detail.content }}</div>
      </template>
      <template #footer>
        <el-button
          v-if="detail?.type === 'BILL'"
          type="primary"
          @click="goDetailAction"
        >去缴费</el-button>
        <el-button
          v-if="detail?.type === 'ORDER'"
          type="primary"
          @click="goDetailAction"
        >查看进度</el-button>
        <el-button @click="detailVisible = false">关闭</el-button>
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
  max-width: 760px;
  margin: 0 auto;
}
.page-head--row {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: var(--pms-spacing-12);
}
.page-head--row :deep(.el-button) {
  flex: 0 0 auto;
}
.message-wrap {
  min-height: 180px;
  display: flex;
  flex-direction: column;
  gap: var(--pms-spacing-16);
}
.message-group {
  display: flex;
  flex-direction: column;
  gap: var(--pms-spacing-8);
}
.message-group__title {
  margin: 0;
  padding: 0 var(--pms-spacing-4);
  color: var(--pms-color-text-muted);
  font-size: var(--pms-font-size-12);
  font-weight: var(--pms-font-weight-medium);
}
.message-list {
  display: flex;
  flex-direction: column;
  border: 1px solid var(--pms-color-border);
  border-radius: var(--pms-radius-lg);
  background: var(--pms-color-surface);
  overflow: hidden;
}
.message-row {
  position: relative;
  display: flex;
  align-items: center;
  gap: var(--pms-spacing-12);
  width: 100%;
  min-height: 58px;
  padding: var(--pms-spacing-12) var(--pms-spacing-16);
  border: 0;
  border-bottom: 1px solid var(--pms-color-border);
  background: var(--pms-color-surface);
  text-align: left;
  cursor: pointer;
  transition: background var(--pms-transition-fast);
}
.message-row:last-child {
  border-bottom: 0;
}
.message-row:hover {
  background: var(--pms-color-surface-muted);
}
.message-row:focus-visible {
  outline: 2px solid var(--pms-color-primary);
  outline-offset: -2px;
}
.message-row__icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 36px;
  height: 36px;
  flex: 0 0 auto;
  border-radius: 50%;
  color: var(--pms-color-text-secondary);
  background: var(--pms-color-surface-muted);
}
.message-row__icon.is-warning {
  color: var(--pms-color-warning);
  background: var(--pms-color-warning-soft);
}
.message-row__icon.is-primary {
  color: var(--pms-color-primary);
  background: var(--pms-color-primary-soft);
}
.message-row__icon.is-success {
  color: var(--pms-color-success);
  background: var(--pms-color-success-soft);
}
.message-row__icon.is-info {
  color: var(--pms-color-info);
  background: var(--pms-color-info-soft);
}
.message-row__title {
  min-width: 0;
  flex: 1;
  color: var(--pms-color-text);
  font-size: var(--pms-font-size-14);
  line-height: 1.4;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.message-row.is-read .message-row__title {
  color: var(--pms-color-text-secondary);
}
.message-row__time {
  flex: 0 0 auto;
  color: var(--pms-color-text-muted);
  font-size: var(--pms-font-size-12);
  white-space: nowrap;
}
.message-row__dot {
  width: 8px;
  height: 8px;
  flex: 0 0 auto;
  border-radius: 50%;
  background: var(--pms-color-danger);
}
.detail-meta {
  margin: 0 0 var(--pms-spacing-12);
  color: var(--pms-color-text-muted);
  font-size: var(--pms-font-size-12);
}
.detail-content {
  color: var(--pms-color-text-secondary);
  font-size: var(--pms-font-size-14);
  line-height: 1.8;
  white-space: pre-wrap;
  word-break: break-word;
}

@media (max-width: 767.98px) {
  .page { max-width: none; }
  .message-row { padding-left: var(--pms-spacing-12); padding-right: var(--pms-spacing-12); }
}
</style>

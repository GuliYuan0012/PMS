<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import {
  listNotifications, unreadNotificationCount, markNotificationRead, readAllNotifications
} from '@/api/notification'
import ResponsiveTable from '@/components/ResponsiveTable.vue'
import ResponsiveSheet from '@/components/ResponsiveSheet.vue'

const TYPES = { BILL: '账单', ORDER: '工单', NOTICE: '公告', SYSTEM: '系统' }
const typeTag = { BILL: 'warning', ORDER: 'primary', NOTICE: 'success', SYSTEM: 'info' }

const loading = ref(false)
const list = ref([])
const total = ref(0)
const page = ref(1)
const pageSize = ref(10)
const unreadCount = ref(0)
const filter = reactive({ type: '', unreadOnly: false })

const detail = ref(null)
const detailVisible = ref(false)

const columns = [
  { prop: 'type', label: '类型', width: 90, priority: 'medium', slot: 'type' },
  { prop: 'title', label: '标题', minWidth: 160, priority: 'high', slot: 'title' },
  { prop: 'content', label: '内容', minWidth: 260, priority: 'high', slot: 'content' },
  { prop: 'created_at', label: '时间', width: 170, priority: 'high' }
]

async function load() {
  loading.value = true
  try {
    const data = await listNotifications({
      page: page.value,
      pageSize: pageSize.value,
      type: filter.type || undefined,
      unreadOnly: filter.unreadOnly || undefined
    })
    list.value = data.list || []
    total.value = data.total || 0
    unreadCount.value = data.unreadCount || 0
  } finally {
    loading.value = false
  }
}

async function loadUnreadCount() {
  try {
    const data = await unreadNotificationCount()
    unreadCount.value = data.count || 0
  } catch {
    unreadCount.value = 0
  }
}

async function openDetail(row) {
  detail.value = row
  detailVisible.value = true
  if (row.is_read === 0) {
    try {
      await markNotificationRead(row.id)
      row.is_read = 1
      await loadUnreadCount()
    } catch {
      // 拦截器已提示
    }
  }
}

async function markRead(row) {
  if (row.is_read === 1) return
  try {
    await markNotificationRead(row.id)
    ElMessage.success('已标记已读')
    await load()
  } catch {
    // 拦截器已提示
  }
}

async function readAll() {
  try {
    const r = await readAllNotifications()
    ElMessage.success(r.updated > 0 ? `已将 ${r.updated} 条消息标为已读` : '没有未读消息')
    await load()
  } catch {
    // 拦截器已提示
  }
}

function onFilterChange() {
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

onMounted(load)
</script>

<template>
  <div class="page">
    <div class="page-head">
      <h2 class="page-title">消息中心</h2>
      <p class="page-subtitle">账单出账、工单派单/评价、合同到期、访客审核等业务提醒</p>
    </div>

    <div class="toolbar">
      <el-select v-model="filter.type" placeholder="全部类型" clearable class="type-select" @change="onFilterChange">
        <el-option v-for="(label, key) in TYPES" :key="key" :label="label" :value="key" />
      </el-select>
      <el-checkbox v-model="filter.unreadOnly" @change="onFilterChange">只看未读</el-checkbox>
      <el-button @click="load">刷新</el-button>
      <div class="grow" />
      <el-tag type="danger" effect="plain">未读 {{ unreadCount }}</el-tag>
      <el-button type="primary" :disabled="unreadCount === 0" @click="readAll">全部标为已读</el-button>
    </div>

    <ResponsiveTable
      :columns="columns"
      :data="list"
      :loading="loading"
      row-key="id"
      empty-text="暂无消息"
      :pagination="{ page, pageSize, total, pageSizes: [10, 20, 50] }"
      :hide-on-single-page="true"
      @page-change="onPageChange"
    >
      <template #type="{ row }">
        <el-tag :type="typeTag[row.type] || 'info'" size="small">{{ TYPES[row.type] || row.type }}</el-tag>
      </template>
      <template #title="{ row }">
        <el-link type="primary" :underline="false" @click="openDetail(row)">
          <span :class="{ unread: row.is_read === 0 }">{{ row.title }}</span>
        </el-link>
        <el-tag v-if="row.is_read === 0" type="danger" size="small" effect="plain" class="unread-tag">未读</el-tag>
      </template>
      <template #content="{ row }">
        <span class="content-text">{{ row.content }}</span>
      </template>
      <template #actions="{ row }">
        <el-button v-if="row.is_read === 0" type="primary" link @click="markRead(row)">标记已读</el-button>
        <span v-else class="sub">已读</span>
      </template>
    </ResponsiveTable>

    <ResponsiveSheet
      v-model="detailVisible"
      :title="detail?.title || '消息详情'"
      width="560px"
      drawer-size="80%"
    >
      <p v-if="detail" class="meta">
        {{ TYPES[detail.type] || detail.type }} · {{ detail.created_at }}
        <span v-if="detail.biz_id"> · 关联业务 #{{ detail.biz_id }}</span>
      </p>
      <div v-if="detail" class="content">{{ detail.content }}</div>
      <template #footer>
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
  max-width: 980px;
  margin: 0 auto;
}
.toolbar { display: flex; gap: var(--pms-spacing-8); flex-wrap: wrap; align-items: center; }
.type-select { width: 130px; }
.grow { flex: 1; }
.sub { color: var(--pms-muted); font-size: var(--pms-font-size-12); }
.unread { font-weight: var(--pms-font-weight-semibold); }
.unread-tag { margin-left: 6px; }
.content-text {
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
  word-break: break-word;
  color: var(--pms-color-text-secondary);
  font-size: var(--pms-font-size-14);
}
.meta { color: var(--pms-muted); font-size: var(--pms-font-size-12); margin: 0 0 12px; }
.content { white-space: pre-wrap; word-break: break-word; font-size: var(--pms-font-size-14); line-height: 1.9; color: var(--pms-color-text-secondary); }

@media (max-width: 767.98px) {
  .page { max-width: none; }
  .type-select { flex: 0 0 auto; }
  .grow { display: none; }
  .toolbar :deep(.el-button) { flex: 0 0 auto; }
}
</style>

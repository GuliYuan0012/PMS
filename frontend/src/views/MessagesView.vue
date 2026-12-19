<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import {
  listNotifications, unreadNotificationCount, markNotificationRead, readAllNotifications
} from '@/api/notification'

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

onMounted(load)
</script>

<template>
  <div class="page">
    <div class="page-head">
      <h2 class="page-title">消息中心</h2>
      <p class="page-subtitle">账单出账、工单派单/评价、合同到期、访客审核等业务提醒</p>
    </div>

    <div class="toolbar">
      <el-select v-model="filter.type" placeholder="全部类型" clearable style="width: 130px" @change="onFilterChange">
        <el-option v-for="(label, key) in TYPES" :key="key" :label="label" :value="key" />
      </el-select>
      <el-checkbox v-model="filter.unreadOnly" @change="onFilterChange">只看未读</el-checkbox>
      <el-button @click="load">刷新</el-button>
      <div class="grow" />
      <el-tag type="danger" effect="plain">未读 {{ unreadCount }}</el-tag>
      <el-button type="primary" :disabled="unreadCount === 0" @click="readAll">全部标为已读</el-button>
    </div>

    <el-table v-loading="loading" :data="list" stripe empty-text="暂无消息">
      <el-table-column label="类型" width="90">
        <template #default="{ row }">
          <el-tag :type="typeTag[row.type] || 'info'" size="small">{{ TYPES[row.type] || row.type }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="标题" min-width="160">
        <template #default="{ row }">
          <el-link type="primary" :underline="false" @click="openDetail(row)">
            <span :class="{ unread: row.is_read === 0 }">{{ row.title }}</span>
          </el-link>
          <el-tag v-if="row.is_read === 0" type="danger" size="small" effect="plain" style="margin-left: 6px">未读</el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="content" label="内容" min-width="260" show-overflow-tooltip />
      <el-table-column prop="created_at" label="时间" width="170" />
      <el-table-column label="操作" width="120">
        <template #default="{ row }">
          <el-button v-if="row.is_read === 0" type="primary" link @click="markRead(row)">标记已读</el-button>
          <span v-else class="sub">已读</span>
        </template>
      </el-table-column>
    </el-table>

    <el-pagination
      v-if="total > pageSize"
      v-model:current-page="page"
      :page-size="pageSize"
      :total="total"
      layout="total, prev, pager, next"
      style="margin-top: 12px"
      @current-change="load"
    />

    <el-dialog v-model="detailVisible" :title="detail?.title || '消息详情'" width="560px">
      <p v-if="detail" class="meta">
        {{ TYPES[detail.type] || detail.type }} · {{ detail.created_at }}
        <span v-if="detail.biz_id"> · 关联业务 #{{ detail.biz_id }}</span>
      </p>
      <div v-if="detail" class="content">{{ detail.content }}</div>
      <template #footer>
        <el-button @click="detailVisible = false">关闭</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.page { display: flex; flex-direction: column; gap: 16px; }
.toolbar { display: flex; gap: 10px; flex-wrap: wrap; align-items: center; }
.grow { flex: 1; }
.sub { color: var(--pms-muted); font-size: 12px; }
.unread { font-weight: 600; }
.meta { color: var(--pms-muted); font-size: 12px; margin: 0 0 12px; }
.content { white-space: pre-wrap; word-break: break-word; font-size: 14px; line-height: 1.9; color: #374151; }
</style>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { myNotices, noticeDetail } from '@/api/notice'
import { useRouter } from 'vue-router'
import EmptyState from '@/components/EmptyState.vue'
import { formatDateTime } from '@/utils/format'

const router = useRouter()
const loading = ref(false)
const list = ref([])
const total = ref(0)
const page = ref(1)
const pageSize = ref(10)

const detail = ref(null)
const detailVisible = ref(false)
const detailLoading = ref(false)

async function load() {
  loading.value = true
  try {
    const data = await myNotices({
      page: page.value,
      pageSize: pageSize.value
    })
    list.value = data.list || []
    total.value = data.total || 0
  } finally {
    loading.value = false
  }
}

async function openDetail(row) {
  detailLoading.value = true
  detailVisible.value = true
  detail.value = null
  try {
    detail.value = await noticeDetail(row.id)
    // 标记已读后刷新列表上的未读徽标
    row.is_read = 1
  } finally {
    detailLoading.value = false
  }
}

onMounted(load)
</script>

<template>
  <div class="page">
    <div class="page-head">
      <h2 class="page-title">公告通知</h2>
      <p class="page-subtitle">物业发布的停水停电、缴费、检修等通知</p>
    </div>

    <el-table v-loading="loading" :data="list" stripe empty-text="暂无公告">
      <template #empty>
        <EmptyState
          title="暂无公告"
          description="物业发布的停水停电、缴费和检修通知会显示在这里。"
          action-text="返回首页"
          @action="router.push('/home')"
        />
      </template>
      <el-table-column label="标题" min-width="200">
        <template #default="{ row }">
          <el-link type="primary" :underline="false" @click="openDetail(row)">{{ row.title }}</el-link>
          <el-tag v-if="!row.is_read" type="danger" size="small" effect="plain" style="margin-left: 8px">未读</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="发布范围" width="140">
        <template #default="{ row }">{{ row.scope_type === 'ALL' ? '全部住户' : row.scope_value }}</template>
      </el-table-column>
      <el-table-column prop="publisher_name" label="发布人" width="120" />
      <el-table-column prop="published_at" label="发布时间" width="180" :formatter="(row) => formatDateTime(row.published_at)" />
      <el-table-column label="操作" width="90">
        <template #default="{ row }">
          <el-button type="primary" link @click="openDetail(row)">查看</el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-pagination
      v-if="total > pageSize"
      v-model:current-page="page"
      :page-size="pageSize"
      :total="total"
      layout="total, prev, pager, next"
      @current-change="load"
    />

    <el-dialog v-model="detailVisible" :title="detail?.title || '公告详情'" width="620px">
      <div v-loading="detailLoading">
        <p v-if="detail" class="meta">
          发布人：{{ detail.publisher_name || '—' }} · 发布时间：{{ formatDateTime(detail.published_at) }} · 已读 {{ detail.read_count }} 人
        </p>
        <div v-if="detail" class="content">{{ detail.content }}</div>
      </div>
      <template #footer>
        <el-button @click="detailVisible = false">关闭</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.page { display: flex; flex-direction: column; gap: 16px; }
.toolbar { display: flex; gap: 10px; flex-wrap: wrap; }
.meta { color: var(--pms-muted); font-size: 12px; margin: 0 0 12px; }
.content {
  white-space: pre-wrap;
  word-break: break-word;
  font-size: 14px;
  line-height: 1.9;
  color: #374151;
}
</style>

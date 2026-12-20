<script setup>
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { myNotices, noticeDetail } from '@/api/notice'
import { formatDateTime } from '@/utils/format'
import AppIcon from '@/components/AppIcon.vue'
import EmptyState from '@/components/EmptyState.vue'
import ResponsiveSheet from '@/components/ResponsiveSheet.vue'
import ResidentTodoCards from '@/components/ResidentTodoCards.vue'

const router = useRouter()
const loadingNotices = ref(false)
const latestNotice = ref(null)

const noticeVisible = ref(false)
const noticeLoading = ref(false)
const noticeData = ref(null)

async function load() {
  loadingNotices.value = true
  try {
    const data = await myNotices({ page: 1, pageSize: 1 })
    latestNotice.value = (data?.list || [])[0] || null
  } finally {
    loadingNotices.value = false
  }
}

function go(path) {
  router.push(path)
}

function goRepair() {
  router.push('/my/repairs/new')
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

    <!-- 区块一：现在需要你做什么（待办卡片组件） -->
    <ResidentTodoCards />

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
      <p v-else-if="loadingNotices" class="empty">正在查看公告…</p>
      <EmptyState
        v-else
        title="暂无公告"
        description="物业发布的停水停电、缴费和检修通知会显示在这里。"
        action-text="查看全部公告"
        :image-size="60"
        @action="go('/notices')"
      />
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
  min-height: 36px;
  padding: 8px 0;
  border: 0;
  background: transparent;
  color: var(--pms-color-primary);
  font-size: var(--pms-font-size-14);
  cursor: pointer;
}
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
.notice-item:hover {
  border-color: var(--pms-color-primary-border);
  background: var(--pms-color-primary-soft);
}
.notice-main {
  min-width: 0;
  flex: 1;
  display: flex;
  flex-direction: column;
  gap: 2px;
}
.notice-main strong {
  color: var(--pms-color-text);
  font-size: var(--pms-font-size-14);
  font-weight: var(--pms-font-weight-medium);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.notice-main small,
.notice-meta {
  color: var(--pms-color-text-muted);
  font-size: var(--pms-font-size-12);
}
.chevron {
  flex: 0 0 auto;
  color: var(--pms-color-text-muted);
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

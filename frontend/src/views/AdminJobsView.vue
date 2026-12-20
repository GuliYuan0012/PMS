<script setup>
import { onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { listJobs, getJobRuns, triggerJob } from '@/api/jobs'
import StatusBadge from '@/components/StatusBadge.vue'
import PageGuide from '@/components/PageGuide.vue'
import EmptyState from '@/components/EmptyState.vue'

const TRIGGER = { CRON: '自动', MANUAL: '手动' }

const loading = ref(false)
const jobs = ref([])
const running = ref({})

const runsVisible = ref(false)
const runsLoading = ref(false)
const runsJob = ref('')
const runs = ref([])

async function load() {
  loading.value = true
  try {
    jobs.value = await listJobs()
  } finally {
    loading.value = false
  }
}

async function trigger(row) {
  try {
    await ElMessageBox.confirm(
      `确定立即手动执行任务「${row.job_name}」吗？执行结果会写入任务记录并保留审计日志。`,
      '手动触发', { type: 'warning', confirmButtonText: '执行', cancelButtonText: '取消' })
  } catch {
    return
  }
  running.value = { ...running.value, [row.job_name]: true }
  try {
    const result = await triggerJob(row.job_name)
    if (result.status === 'SUCCESS') {
      ElMessage.success(`执行成功（${result.durationMs}ms）：${result.message || ''}`)
    } else if (result.status === 'SKIPPED') {
      ElMessage.warning(result.message || '任务正在其他实例执行，已跳过')
    } else {
      ElMessage.error('任务执行失败了，请稍后重试；可在执行记录中查看原因')
    }
    await load()
  } catch {
    // 拦截器已提示
  } finally {
    const next = { ...running.value }
    delete next[row.job_name]
    running.value = next
  }
}

async function showRuns(row) {
  runsJob.value = row.job_name
  runsVisible.value = true
  runsLoading.value = true
  try {
    runs.value = await getJobRuns(row.job_name, 30)
  } finally {
    runsLoading.value = false
  }
}

onMounted(load)
</script>

<template>
  <div class="page">
    <PageGuide />
    <div class="page-head">
      <h2 class="page-title">定时任务</h2>
      <p class="page-subtitle">
        注册表（任务名 / cron / 上次执行 / 结果 / 耗时）；统一包装器 + MySQL GET_LOCK 分布式锁；cron 按 Asia/Shanghai 解析
      </p>
    </div>

    <div class="toolbar">
      <el-button @click="load">刷新</el-button>
      <span class="hint">任务执行可能触发状态流转（访客过期、合同到期、巡检任务等），统一走状态流转引擎</span>
    </div>

    <el-table v-loading="loading && jobs.length > 0" :data="jobs" stripe empty-text="暂无定时任务">
        <template #empty>
          <div v-if="loading" style="padding: 12px 16px"><el-skeleton :rows="5" animated /></div>
          <EmptyState
            v-else
            title="暂无定时任务"
            description="系统启动后会自动注册定时任务；当前没有任务，可刷新页面后重试。"
          />
        </template>
      <el-table-column prop="job_name" label="任务名" min-width="190" />
      <el-table-column prop="description" label="说明" min-width="240" show-overflow-tooltip />
      <el-table-column label="cron" min-width="140">
        <template #default="{ row }"><code class="cron">{{ row.cron_expression }}</code></template>
      </el-table-column>
      <el-table-column label="启用" width="70">
        <template #default="{ row }">
          <el-tag :type="row.enabled ? 'success' : 'info'" size="small">{{ row.enabled ? '是' : '否' }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="last_run_at" label="上次执行" width="170" />
      <el-table-column label="上次结果" width="90">
        <template #default="{ row }">
          <StatusBadge v-if="row.last_status" module="JOB" :status="row.last_status" size="sm" />
          <span v-else class="muted">—</span>
        </template>
      </el-table-column>
      <el-table-column label="耗时" width="100">
        <template #default="{ row }">
          <span v-if="row.last_duration_ms != null">{{ row.last_duration_ms }} ms</span>
          <span v-else class="muted">—</span>
        </template>
      </el-table-column>
      <el-table-column label="触发" width="80">
        <template #default="{ row }">{{ TRIGGER[row.last_trigger] || row.last_trigger || '—' }}</template>
      </el-table-column>
      <el-table-column prop="last_message" label="结果说明" min-width="200" show-overflow-tooltip />
      <el-table-column label="操作" width="170" fixed="right">
        <template #default="{ row }">
          <el-button type="primary" link :loading="!!running[row.job_name]" @click="trigger(row)">手动触发</el-button>
          <el-button link @click="showRuns(row)">执行记录</el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-dialog v-model="runsVisible" :title="`执行记录 - ${runsJob}`" width="760px">
      <el-table v-loading="runsLoading" :data="runs" size="small" stripe empty-text="暂无执行记录">
        <el-table-column prop="started_at" label="开始时间" width="170" />
        <el-table-column label="触发" width="70">
          <template #default="{ row }">{{ TRIGGER[row.trigger_type] || row.trigger_type }}</template>
        </el-table-column>
        <el-table-column prop="operator_id" label="操作人" width="80" />
        <el-table-column label="结果" width="80">
          <template #default="{ row }">
            <StatusBadge module="JOB" :status="row.status" size="sm" />
          </template>
        </el-table-column>
        <el-table-column label="耗时" width="90">
          <template #default="{ row }">{{ row.duration_ms }} ms</template>
        </el-table-column>
        <el-table-column prop="message" label="结果说明" min-width="200" show-overflow-tooltip />
      </el-table>
    </el-dialog>
  </div>
</template>

<style scoped>
.page { display: flex; flex-direction: column; gap: 16px; }
.toolbar { display: flex; gap: 12px; align-items: center; flex-wrap: wrap; }
.cron { font-family: ui-monospace, SFMono-Regular, Menlo, monospace; font-size: 12px; }
.hint { color: var(--pms-muted); font-size: 12px; }
.muted { color: var(--pms-muted); }
</style>

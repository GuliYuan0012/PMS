<script setup>
import { computed, nextTick, onMounted, reactive, ref } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import request from '@/api/request'
import { friendlyError } from '@/utils/error'
import { getFinanceReport, downloadFinanceReport } from '@/api/finance'

const route = useRoute()
const focusArrears = computed(() => route.query.focus === 'arrears')

const loading = ref(false)
const exporting = ref(false)
const data = ref(null)
const projects = ref([])
const filter = reactive({ projectId: null, startMonth: '', endMonth: '' })

function pad(n) {
  return String(n).padStart(2, '0')
}

function defaultRange() {
  const now = new Date()
  const end = `${now.getFullYear()}-${pad(now.getMonth() + 1)}`
  const s = new Date(now.getFullYear(), now.getMonth() - 11, 1)
  filter.startMonth = `${s.getFullYear()}-${pad(s.getMonth() + 1)}`
  filter.endMonth = end
}

function yuan(fen) {
  if (fen == null) return '—'
  return '¥' + (Number(fen) / 100).toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
}

async function loadProjects() {
  try {
    const res = await request.get('/admin/projects', { params: { page: 1, pageSize: 50 } })
    projects.value = res.list || []
  } catch {
    projects.value = []
  }
}

async function load() {
  loading.value = true
  try {
    data.value = await getFinanceReport({
      projectId: filter.projectId || undefined,
      startMonth: filter.startMonth || undefined,
      endMonth: filter.endMonth || undefined
    })
  } catch {
    // 拦截器已提示
  } finally {
    loading.value = false
  }
}

async function exportReport() {
  exporting.value = true
  try {
    await downloadFinanceReport({
      projectId: filter.projectId || undefined,
      startMonth: filter.startMonth || undefined,
      endMonth: filter.endMonth || undefined
    })
    ElMessage.success('报表已导出（文件名为 finance-report_时间戳.xlsx）')
  } catch (e) {
    ElMessage.error(friendlyError(e, { audience: 'admin' }))
  } finally {
    exporting.value = false
  }
}

onMounted(async () => {
  defaultRange()
  if (typeof route.query.startMonth === 'string' && route.query.startMonth) filter.startMonth = route.query.startMonth
  if (typeof route.query.endMonth === 'string' && route.query.endMonth) filter.endMonth = route.query.endMonth
  await loadProjects()
  await load()
  if (focusArrears.value) {
    await nextTick()
    document.querySelector('.stat--arrears')?.scrollIntoView({ block: 'center', behavior: 'smooth' })
  }
})
</script>

<template>
  <div class="page">
    <div class="page-head">
      <h2 class="page-title">财务报表</h2>
      <p class="page-subtitle">应收 / 实收 / 欠费（按月、按小区、按收费项目）、缴费方式分布、退款汇总，可导出 Excel</p>
    </div>

    <div class="toolbar">
      <el-select v-model="filter.projectId" placeholder="全部小区" clearable style="width: 180px">
        <el-option v-for="p in projects" :key="p.id" :label="p.name" :value="p.id" />
      </el-select>
      <el-date-picker v-model="filter.startMonth" type="month" value-format="YYYY-MM" placeholder="开始月份" style="width: 140px" />
      <el-date-picker v-model="filter.endMonth" type="month" value-format="YYYY-MM" placeholder="结束月份" style="width: 140px" />
      <el-button type="primary" @click="load">查询</el-button>
      <el-button @click="defaultRange(); load()">近 12 个月</el-button>
      <el-tag v-if="focusArrears" type="warning" effect="plain">关注：欠费</el-tag>
      <el-button type="success" :loading="exporting" style="margin-left: auto" @click="exportReport">导出 Excel</el-button>
    </div>

    <div v-loading="loading">
      <div v-if="data" class="stats">
        <el-card shadow="never" class="stat">
          <div class="stat-label">应收合计</div>
          <div class="stat-value">{{ yuan(data.summary.receivableFen) }}</div>
        </el-card>
        <el-card shadow="never" class="stat">
          <div class="stat-label">实收合计</div>
          <div class="stat-value">{{ yuan(data.summary.receivedFen) }}</div>
          <div class="stat-sub">收费率 {{ data.summary.collectionRate }}%</div>
        </el-card>
        <el-card shadow="never" class="stat stat--arrears" :class="{ 'is-focus': focusArrears }">
          <div class="stat-label">欠费</div>
          <div class="stat-value">{{ yuan(data.summary.arrearsFen) }}</div>
        </el-card>
        <el-card shadow="never" class="stat">
          <div class="stat-label">退款合计</div>
          <div class="stat-value">{{ yuan(data.summary.refundFen) }}</div>
          <div class="stat-sub">{{ data.summary.refundCount }} 笔</div>
        </el-card>
      </div>

      <template v-if="data">
        <el-card shadow="never" class="block">
          <template #header>按月汇总</template>
          <el-table :data="data.monthly" size="small" stripe empty-text="暂无数据">
            <el-table-column prop="month" label="账期" width="110" />
            <el-table-column label="应收" min-width="130">
              <template #default="{ row }">{{ yuan(row.receivableFen) }}</template>
            </el-table-column>
            <el-table-column label="实收" min-width="130">
              <template #default="{ row }">{{ yuan(row.receivedFen) }}</template>
            </el-table-column>
            <el-table-column label="欠费" min-width="130">
              <template #default="{ row }">{{ yuan(row.arrearsFen) }}</template>
            </el-table-column>
            <el-table-column label="收费率" width="100">
              <template #default="{ row }">{{ row.collectionRate }}%</template>
            </el-table-column>
          </el-table>
        </el-card>

        <div class="two-col">
          <el-card shadow="never" class="block">
            <template #header>按小区</template>
            <el-table :data="data.byProject" size="small" stripe empty-text="暂无数据">
              <el-table-column prop="projectName" label="小区" min-width="120" />
              <el-table-column label="应收" min-width="110">
                <template #default="{ row }">{{ yuan(row.receivableFen) }}</template>
              </el-table-column>
              <el-table-column label="实收" min-width="110">
                <template #default="{ row }">{{ yuan(row.receivedFen) }}</template>
              </el-table-column>
              <el-table-column label="欠费" min-width="110">
                <template #default="{ row }">{{ yuan(row.arrearsFen) }}</template>
              </el-table-column>
            </el-table>
          </el-card>

          <el-card shadow="never" class="block">
            <template #header>按收费项目</template>
            <el-table :data="data.byFeeItem" size="small" stripe empty-text="暂无数据">
              <el-table-column prop="feeName" label="收费项目" min-width="120" />
              <el-table-column label="应收" min-width="110">
                <template #default="{ row }">{{ yuan(row.receivableFen) }}</template>
              </el-table-column>
              <el-table-column label="实收" min-width="110">
                <template #default="{ row }">{{ yuan(row.receivedFen) }}</template>
              </el-table-column>
              <el-table-column label="欠费" min-width="110">
                <template #default="{ row }">{{ yuan(row.arrearsFen) }}</template>
              </el-table-column>
            </el-table>
          </el-card>
        </div>

        <div class="two-col">
          <el-card shadow="never" class="block">
            <template #header>缴费方式分布</template>
            <el-table :data="data.channelDistribution" size="small" stripe>
              <el-table-column prop="name" label="缴费方式" width="110" />
              <el-table-column prop="count" label="笔数" width="90" />
              <el-table-column label="金额" min-width="140">
                <template #default="{ row }">{{ yuan(row.amountFen) }}</template>
              </el-table-column>
            </el-table>
          </el-card>

          <el-card shadow="never" class="block">
            <template #header>退款汇总</template>
            <el-table :data="data.refund.byMonth" size="small" stripe empty-text="暂无退款">
              <el-table-column prop="month" label="月份" width="110" />
              <el-table-column prop="count" label="笔数" width="90" />
              <el-table-column label="金额" min-width="130">
                <template #default="{ row }">{{ yuan(row.amountFen) }}</template>
              </el-table-column>
            </el-table>
            <el-table :data="data.refund.byScene" size="small" stripe style="margin-top: 10px" empty-text="暂无退款场景">
              <el-table-column prop="scene" label="退款场景" width="130" />
              <el-table-column prop="count" label="笔数" width="90" />
              <el-table-column label="金额" min-width="130">
                <template #default="{ row }">{{ yuan(row.amountFen) }}</template>
              </el-table-column>
            </el-table>
          </el-card>
        </div>
      </template>
    </div>
  </div>
</template>

<style scoped>
.page { display: flex; flex-direction: column; gap: 16px; }
.toolbar { display: flex; gap: 10px; flex-wrap: wrap; align-items: center; }
.stats { display: grid; grid-template-columns: repeat(4, 1fr); gap: 16px; margin-bottom: 16px; }
.stat-label { color: var(--pms-muted); font-size: 13px; }
.stat-value { font-size: 24px; font-weight: 700; margin-top: 6px; color: var(--pms-primary); }
.stat-sub { color: var(--pms-muted); font-size: 12px; margin-top: 4px; }
.stat.is-focus { border-color: var(--pms-color-warning); box-shadow: 0 0 0 2px var(--pms-color-warning-soft); }
.block { margin-bottom: 16px; }
.two-col { display: grid; grid-template-columns: 1fr 1fr; gap: 16px; }
@media (max-width: 900px) {
  .stats { grid-template-columns: repeat(2, 1fr); }
  .two-col { grid-template-columns: 1fr; }
}
</style>

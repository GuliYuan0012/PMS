<script setup>
import { nextTick, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import * as echarts from 'echarts'
import { ElMessage } from 'element-plus'
import request from '@/api/request'
import { dashboardOverview } from '@/api/dashboard'

const loading = ref(false)
const projects = ref([])
const filters = reactive({ projectId: null, startDate: '', endDate: '' })
const data = ref(null)

const collectionRef = ref(null)
const arrearsRef = ref(null)
const ordersRef = ref(null)
const ratingRef = ref(null)
const chartRefs = { collection: collectionRef, arrears: arrearsRef, orders: ordersRef, rating: ratingRef }
let charts = {}

function money(fen) {
  return '¥' + ((Number(fen || 0)) / 100).toFixed(2)
}

async function loadProjects() {
  try {
    const all = await request.get('/admin/projects', { params: { page: 1, pageSize: 50 } })
    projects.value = all.list || []
  } catch {
    projects.value = []
  }
}

function defaultRange() {
  const end = new Date()
  const start = new Date(end.getFullYear(), end.getMonth() - 5, 1)
  const fmt = (d) => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
  filters.startDate = fmt(start)
  filters.endDate = fmt(end)
}

async function load() {
  loading.value = true
  try {
    data.value = await dashboardOverview({
      projectId: filters.projectId || undefined,
      startDate: filters.startDate || undefined,
      endDate: filters.endDate || undefined
    })
    await nextTick()
    renderCharts()
  } catch (e) {
    ElMessage.error('看板数据加载失败')
  } finally {
    loading.value = false
  }
}

function initChart(key) {
  const el = chartRefs[key].value
  if (!el) return null
  if (!charts[key]) charts[key] = echarts.init(el)
  return charts[key]
}

function renderCharts() {
  if (!data.value) return
  const d = data.value

  // 1) 收费率趋势
  const c1 = initChart('collection')
  if (c1) {
    c1.setOption({
      tooltip: { trigger: 'axis' },
      legend: { data: ['应收', '实收', '收费率'] },
      grid: { left: 10, right: 20, top: 40, bottom: 20, containLabel: true },
      xAxis: { type: 'category', data: d.collection.months },
      yAxis: [
        { type: 'value', name: '金额(元)' },
        { type: 'value', name: '收费率(%)', max: 100 }
      ],
      series: [
        { name: '应收', type: 'bar', data: d.collection.receivableFen.map((v) => v / 100), itemStyle: { color: '#c6d4ff' } },
        { name: '实收', type: 'bar', data: d.collection.paidFen.map((v) => v / 100), itemStyle: { color: '#2f6bff' } },
        {
          name: '收费率', type: 'line', yAxisIndex: 1, smooth: true,
          data: d.collection.rate, itemStyle: { color: '#7c3aed' }
        }
      ]
    })
  }

  // 2) 欠费分布
  const c2 = initChart('arrears')
  if (c2) {
    c2.setOption({
      tooltip: { trigger: 'item', formatter: '{b}: ¥{c}' },
      legend: { bottom: 0 },
      series: [{
        name: '欠费金额(元)',
        type: 'pie',
        radius: ['42%', '68%'],
        data: (d.arrears.byStatus || []).map((x) => ({ name: x.name, value: x.value / 100 })),
        label: { formatter: '{b}\n¥{c}' }
      }]
    })
  }

  // 3) 工单完成率与平均处理时长
  const c3 = initChart('orders')
  if (c3) {
    c3.setOption({
      tooltip: { trigger: 'axis' },
      legend: { data: ['完成率', '平均处理时长'] },
      grid: { left: 10, right: 20, top: 40, bottom: 20, containLabel: true },
      xAxis: { type: 'category', data: d.orders.months },
      yAxis: [
        { type: 'value', name: '完成率(%)', max: 100 },
        { type: 'value', name: '小时' }
      ],
      series: [
        { name: '完成率', type: 'bar', data: d.orders.completionRate, itemStyle: { color: '#2f6bff' } },
        {
          name: '平均处理时长', type: 'line', yAxisIndex: 1, smooth: true,
          data: d.orders.avgHandleHours, itemStyle: { color: '#f59e0b' }
        }
      ]
    })
  }

  // 4) 评价均分与星级分布
  const c4 = initChart('rating')
  if (c4) {
    c4.setOption({
      tooltip: { trigger: 'axis' },
      grid: { left: 10, right: 20, top: 40, bottom: 20, containLabel: true },
      xAxis: { type: 'category', data: (d.rating.distribution || []).map((x) => x.name) },
      yAxis: [{ type: 'value', name: '条数' }],
      series: [{
        name: '评价数',
        type: 'bar',
        barWidth: '40%',
        data: (d.rating.distribution || []).map((x) => x.value),
        itemStyle: { color: '#7c3aed' },
        label: { show: true, position: 'top' }
      }]
    })
  }
}

function resizeCharts() {
  Object.values(charts).forEach((c) => c && c.resize())
}

onMounted(async () => {
  defaultRange()
  await loadProjects()
  await load()
  window.addEventListener('resize', resizeCharts)
})

onBeforeUnmount(() => {
  window.removeEventListener('resize', resizeCharts)
  Object.values(charts).forEach((c) => c && c.dispose())
  charts = {}
})
</script>

<template>
  <div class="page">
    <div class="page-head">
      <h2 class="page-title">经营看板</h2>
      <p class="page-subtitle">收费率、欠费、工单处理与评价四类指标（可按小区与时间范围筛选）</p>
    </div>

    <div class="toolbar">
      <el-select v-model="filters.projectId" placeholder="全部小区" clearable style="width: 200px">
        <el-option v-for="p in projects" :key="p.id" :label="p.name" :value="p.id" />
      </el-select>
      <el-date-picker
        v-model="filters.startDate"
        type="date"
        value-format="YYYY-MM-DD"
        placeholder="开始日期"
        style="width: 150px"
      />
      <el-date-picker
        v-model="filters.endDate"
        type="date"
        value-format="YYYY-MM-DD"
        placeholder="结束日期"
        style="width: 150px"
      />
      <el-button type="primary" @click="load">查询</el-button>
      <el-button @click="defaultRange(); load()">近半年</el-button>
    </div>

    <div v-loading="loading">
      <div v-if="data" class="stats">
        <el-card shadow="never" class="stat">
          <div class="stat-label">收费率（最新月）</div>
          <div class="stat-value">{{ data.summary.collectionRate }}%</div>
        </el-card>
        <el-card shadow="never" class="stat">
          <div class="stat-label">欠费总额 / 户数</div>
          <div class="stat-value">{{ money(data.summary.arrearsTotalFen) }}</div>
          <div class="stat-sub">{{ data.summary.arrearsHouses }} 户</div>
        </el-card>
        <el-card shadow="never" class="stat">
          <div class="stat-label">工单完成率</div>
          <div class="stat-value">{{ data.summary.orderCompletionRate }}%</div>
          <div class="stat-sub">平均处理 {{ data.summary.avgHandleHours }} 小时</div>
        </el-card>
        <el-card shadow="never" class="stat">
          <div class="stat-label">评价均分</div>
          <div class="stat-value">{{ data.summary.avgRating }}</div>
          <div class="stat-sub">{{ data.rating.count }} 条评价</div>
        </el-card>
      </div>

      <div class="charts">
        <el-card shadow="never" class="chart-card">
          <template #header>收费率趋势（按月）</template>
          <div ref="collectionRef" class="chart"></div>
        </el-card>
        <el-card shadow="never" class="chart-card">
          <template #header>欠费分布（待缴 / 逾期）</template>
          <div ref="arrearsRef" class="chart"></div>
        </el-card>
        <el-card shadow="never" class="chart-card">
          <template #header>工单完成率与平均处理时长</template>
          <div ref="ordersRef" class="chart"></div>
        </el-card>
        <el-card shadow="never" class="chart-card">
          <template #header>评价星级分布</template>
          <div ref="ratingRef" class="chart"></div>
        </el-card>
      </div>
    </div>
  </div>
</template>

<style scoped>
.page { display: flex; flex-direction: column; gap: 16px; }
.toolbar { display: flex; gap: 10px; flex-wrap: wrap; align-items: center; }
.stats { display: grid; grid-template-columns: repeat(4, 1fr); gap: 16px; margin-bottom: 16px; }
.stat-label { color: var(--pms-muted); font-size: 13px; }
.stat-value { font-size: 26px; font-weight: 700; margin-top: 6px; color: var(--pms-primary); }
.stat-sub { color: var(--pms-muted); font-size: 12px; margin-top: 4px; }
.charts { display: grid; grid-template-columns: repeat(2, 1fr); gap: 16px; }
.chart { height: 300px; width: 100%; }
@media (max-width: 900px) {
  .stats { grid-template-columns: repeat(2, 1fr); }
  .charts { grid-template-columns: 1fr; }
}
</style>

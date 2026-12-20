<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import * as echarts from 'echarts'
import { ElMessage } from 'element-plus'
import request from '@/api/request'
import { dashboardOverview } from '@/api/dashboard'
import { getFinanceReport } from '@/api/finance'
import { useBreakpoint } from '@/composables/useBreakpoint'
import { getChartPalette, toneColor } from '@/utils/chartTheme'
import { STATUS_PALETTES } from '@/config/statusMap'
import { formatMoney } from '@/utils/format'
import DashboardMetricCard from '@/components/DashboardMetricCard.vue'
import DashboardChartCard from '@/components/DashboardChartCard.vue'
import ResponsiveDatePicker from '@/components/ResponsiveDatePicker.vue'

const { isMobile } = useBreakpoint()

const loading = ref(false)
const projects = ref([])
const filters = reactive({ projectId: null, startDate: '', endDate: '' })
const data = ref(null)
const finance = ref(null)

const collectionRef = ref(null)
const orderRef = ref(null)
const paymentRef = ref(null)
const chartRefs = { collection: collectionRef, order: orderRef, payment: paymentRef }
let charts = {}
let resizeObserver = null
const legendOpen = reactive({ collection: false, order: false, payment: false })

function money(fen) {
  return formatMoney(fen)
}

async function loadProjects() {
  try {
    const all = await request.get('/admin/projects', { params: { page: 1, pageSize: 50 } })
    projects.value = all.list || []
  } catch {
    projects.value = []
  }
}

function formatLocalDate(d) {
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
}

function defaultRange() {
  const end = new Date()
  const start = new Date(end.getFullYear(), end.getMonth() - 5, 1)
  filters.startDate = formatLocalDate(start)
  filters.endDate = formatLocalDate(end)
}

function financeMonthRange() {
  const now = new Date()
  const fallback = `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}`
  const startMonth = (filters.startDate || '').slice(0, 7) || fallback
  const endMonth = (filters.endDate || '').slice(0, 7) || startMonth
  return { startMonth, endMonth }
}

async function load() {
  loading.value = true
  try {
    const params = {
      projectId: filters.projectId || undefined,
      startDate: filters.startDate || undefined,
      endDate: filters.endDate || undefined
    }
    const months = financeMonthRange()
    const [dashResult, financeResult] = await Promise.allSettled([
      dashboardOverview(params),
      getFinanceReport({
        projectId: filters.projectId || undefined,
        startMonth: months.startMonth,
        endMonth: months.endMonth
      })
    ])
    if (dashResult.status !== 'fulfilled') throw dashResult.reason
    data.value = dashResult.value
    finance.value = financeResult.status === 'fulfilled' ? financeResult.value : null
    await nextTick()
    renderCharts()
    setupResizeObserver()
  } catch {
    // 错误提示由请求拦截器统一显示（管理端技术错误含 requestId）
  } finally {
    loading.value = false
  }
}

function resetRange() {
  defaultRange()
  load()
}

// ---------------- 顶部指标卡（环比：最新月 vs 上一月） ----------------
function seriesChange(series) {
  const arr = Array.isArray(series) ? series : []
  if (arr.length < 2) return null
  const prev = Number(arr[arr.length - 2])
  const curr = Number(arr[arr.length - 1])
  if (!Number.isFinite(prev) || !Number.isFinite(curr)) return null
  if (prev === 0) return curr === 0 ? 0 : null
  return ((curr - prev) / Math.abs(prev)) * 100
}

function lastItem(arr) {
  return Array.isArray(arr) && arr.length ? arr[arr.length - 1] : null
}

function makeMetric({ key, title, value, suffix, sub, icon, change, betterWhen }) {
  const valid = change !== null && change !== undefined && Number.isFinite(change)
  let direction = 'flat'
  let tone = 'neutral'
  if (valid && Math.abs(change) > 1e-9) {
    direction = change > 0 ? 'up' : 'down'
    tone = (betterWhen === 'up' && change > 0) || (betterWhen === 'down' && change < 0)
      ? 'positive'
      : 'negative'
  }
  return {
    key,
    title,
    value,
    suffix,
    sub,
    icon,
    change: valid ? change : null,
    direction,
    tone,
    trendLabel: '环比'
  }
}

const metrics = computed(() => {
  if (!data.value) return []
  const d = data.value
  const s = d.summary || {}
  const o = d.orders?.overall || {}
  const orderMonths = d.orders?.months || []
  const orderTotals = d.orders?.total || []
  const latestOrderTotal = lastItem(orderTotals) ?? o.total ?? 0
  const orderLatestMonth = lastItem(orderMonths) || '—'

  return [
    makeMetric({
      key: 'collection',
      title: '收费率',
      value: Number(s.collectionRate || 0).toFixed(1),
      suffix: '%',
      sub: `最新账期 ${lastItem(d.collection?.months) || '—'}`,
      icon: 'chart',
      change: seriesChange(d.collection?.rate),
      betterWhen: 'up'
    }),
    makeMetric({
      key: 'arrears',
      title: '欠费金额',
      value: money(s.arrearsTotalFen),
      suffix: '',
      sub: `${s.arrearsHouses || 0} 户欠费`,
      icon: 'receipt',
      change: seriesChange((finance.value?.monthly || []).map((m) => m.arrearsFen)),
      betterWhen: 'down'
    }),
    makeMetric({
      key: 'orderCompletion',
      title: '工单完成率',
      value: Number(s.orderCompletionRate || 0).toFixed(1),
      suffix: '%',
      sub: `完成 ${o.completed ?? 0} / ${o.total ?? 0} 单`,
      icon: 'wrench',
      change: seriesChange(d.orders?.completionRate),
      betterWhen: 'up'
    }),
    makeMetric({
      key: 'avgHandleHours',
      title: '平均处理时长',
      value: Number(s.avgHandleHours || 0).toFixed(1),
      suffix: 'h',
      sub: '工单平均处理时长',
      icon: 'clock',
      change: seriesChange(d.orders?.avgHandleHours),
      betterWhen: 'down'
    }),
    makeMetric({
      key: 'rating',
      title: '评价均分',
      value: Number(s.avgRating || 0).toFixed(1),
      suffix: '分',
      sub: `${d.rating?.count ?? 0} 条评价`,
      icon: 'trophy',
      change: seriesChange(d.rating?.monthlyAvg),
      betterWhen: 'up'
    }),
    makeMetric({
      key: 'orderVolume',
      title: '工单量（最新月）',
      value: latestOrderTotal,
      suffix: '单',
      sub: `${orderLatestMonth} · 所选时段共 ${o.total ?? 0} 单`,
      icon: 'clipboard',
      change: seriesChange(orderTotals),
      betterWhen: 'up'
    })
  ]
})

const paymentRows = computed(() =>
  (finance.value?.channelDistribution || []).filter((x) => Number(x.amountFen) > 0))

// ---------------- 图表 ----------------
function initChart(key) {
  const el = chartRefs[key]?.value
  if (!el) return null
  if (!charts[key]) {
    charts[key] = echarts.init(el)
  }
  return charts[key]
}

function showLegend(key) {
  return !isMobile.value || legendOpen[key]
}

function toggleLegend(key) {
  legendOpen[key] = !legendOpen[key]
  renderCharts()
}

function tooltipBase(palette, extra = {}) {
  return {
    backgroundColor: palette.surface,
    borderColor: palette.border,
    borderWidth: 1,
    textStyle: { color: palette.text, fontSize: 12 },
    extraCssText: 'box-shadow: 0 6px 24px rgba(31,45,80,.12); border-radius: 10px;',
    ...extra
  }
}

function legendConfig(palette, show) {
  return {
    show,
    bottom: 0,
    left: 'center',
    icon: 'roundRect',
    itemWidth: 12,
    itemHeight: 8,
    itemGap: 14,
    textStyle: { color: palette.textSecondary, fontSize: 12 }
  }
}

function renderCharts() {
  if (!data.value) return
  const palette = getChartPalette()
  const d = data.value

  // 1) 收费趋势（按月应收 / 实收 / 收费率）
  const c1 = initChart('collection')
  if (c1) {
    const show = showLegend('collection')
    c1.setOption({
      textStyle: { fontFamily: palette.fontFamily },
      tooltip: tooltipBase(palette, { trigger: 'axis' }),
      legend: legendConfig(palette, show),
      grid: { left: 8, right: 12, top: 32, bottom: show ? 42 : 12, containLabel: true },
      xAxis: {
        type: 'category',
        boundaryGap: true,
        data: d.collection?.months || [],
        axisLine: { lineStyle: { color: palette.border } },
        axisTick: { show: false },
        axisLabel: { color: palette.muted, fontSize: 11 }
      },
      yAxis: [
        {
          type: 'value',
          name: '金额(元)',
          nameTextStyle: { color: palette.muted, fontSize: 11 },
          axisLabel: { color: palette.muted, fontSize: 11 },
          splitLine: { lineStyle: { color: palette.grid } }
        },
        {
          type: 'value',
          name: '收费率(%)',
          max: 100,
          nameTextStyle: { color: palette.muted, fontSize: 11 },
          axisLabel: { color: palette.muted, fontSize: 11 },
          splitLine: { show: false }
        }
      ],
      series: [
        {
          name: '应收',
          type: 'bar',
          barMaxWidth: 22,
          data: (d.collection?.receivableFen || []).map((v) => Number(v) / 100),
          itemStyle: { color: palette.primarySoft, borderRadius: [4, 4, 0, 0] }
        },
        {
          name: '实收',
          type: 'bar',
          barMaxWidth: 22,
          data: (d.collection?.paidFen || []).map((v) => Number(v) / 100),
          itemStyle: { color: palette.success, borderRadius: [4, 4, 0, 0] }
        },
        {
          name: '收费率',
          type: 'line',
          yAxisIndex: 1,
          smooth: true,
          symbol: 'circle',
          symbolSize: 6,
          data: d.collection?.rate || [],
          lineStyle: { width: 2, color: palette.secondary },
          itemStyle: { color: palette.secondary }
        }
      ]
    }, true)
  }

  // 2) 工单分布（已完成 / 未完成；色值来自状态色板 tone）
  const c2 = initChart('order')
  if (c2) {
    const o = d.orders?.overall || {}
    const total = Number(o.total || 0)
    const completed = Number(o.completed || 0)
    const completedColor = toneColor(STATUS_PALETTES.REPAIR_ORDER.COMPLETED.tone, palette)
    const unfinishedColor = toneColor(STATUS_PALETTES.REPAIR_ORDER.IN_PROGRESS.tone, palette)
    c2.setOption({
      textStyle: { fontFamily: palette.fontFamily },
      tooltip: tooltipBase(palette, { trigger: 'item', formatter: '{b}: {c} 单 ({d}%)' }),
      legend: legendConfig(palette, showLegend('order')),
      series: [{
        name: '工单分布',
        type: 'pie',
        radius: isMobile.value ? ['42%', '64%'] : ['46%', '68%'],
        center: ['50%', isMobile.value ? '46%' : '46%'],
        avoidLabelOverlap: true,
        itemStyle: { borderColor: palette.surface, borderWidth: 2, borderRadius: 6 },
        label: {
          show: !isMobile.value,
          formatter: '{b}\n{c} 单',
          color: palette.textSecondary,
          fontSize: 11
        },
        labelLine: { show: !isMobile.value },
        data: [
          { name: '已完成', value: completed, itemStyle: { color: completedColor } },
          { name: '未完成', value: Math.max(0, total - completed), itemStyle: { color: unfinishedColor } }
        ]
      }]
    }, true)
  }

  // 3) 缴费方式（现有财务报表聚合接口 channelDistribution）
  const c3 = initChart('payment')
  if (c3) {
    const rows = paymentRows.value
    const channelColors = {
      CASH: palette.warning,
      WECHAT: palette.success,
      ALIPAY: palette.primary,
      BANK: palette.secondary
    }
    const paletteList = [palette.primary, palette.success, palette.warning, palette.secondary, palette.info]
    c3.setOption({
      textStyle: { fontFamily: palette.fontFamily },
      tooltip: tooltipBase(palette, {
        trigger: 'item',
        formatter: (p) => `${p.name}<br/>${money(Number(p.value) * 100)}（${p.percent}%）`
      }),
      legend: legendConfig(palette, showLegend('payment')),
      series: [{
        name: '缴费方式',
        type: 'pie',
        radius: isMobile.value ? ['42%', '64%'] : ['46%', '68%'],
        center: ['50%', '46%'],
        avoidLabelOverlap: true,
        itemStyle: { borderColor: palette.surface, borderWidth: 2, borderRadius: 6 },
        label: {
          show: !isMobile.value,
          formatter: '{b}\n{d}%',
          color: palette.textSecondary,
          fontSize: 11
        },
        labelLine: { show: !isMobile.value },
        data: rows.map((x, i) => ({
          name: x.name || x.channel,
          value: Number(x.amountFen) / 100,
          itemStyle: { color: channelColors[x.channel] || paletteList[i % paletteList.length] }
        }))
      }]
    }, true)
  }
}

function resizeCharts() {
  Object.values(charts).forEach((chart) => chart && chart.resize())
}

let resizeFrame = null
function scheduleResize() {
  if (resizeFrame) return
  resizeFrame = window.requestAnimationFrame(() => {
    resizeFrame = null
    resizeCharts()
  })
}

function setupResizeObserver() {
  if (resizeObserver) {
    resizeObserver.disconnect()
    resizeObserver = null
  }
  if (typeof ResizeObserver === 'undefined') return
  resizeObserver = new ResizeObserver(() => scheduleResize())
  Object.values(chartRefs).forEach((ref) => {
    if (ref.value) resizeObserver.observe(ref.value)
  })
}

watch(isMobile, async () => {
  if (isMobile.value) {
    legendOpen.collection = false
    legendOpen.order = false
    legendOpen.payment = false
  }
  await nextTick()
  renderCharts()
  setupResizeObserver()
  resizeCharts()
})

onMounted(async () => {
  defaultRange()
  await loadProjects()
  await load()
  window.addEventListener('resize', resizeCharts)
})

onBeforeUnmount(() => {
  window.removeEventListener('resize', resizeCharts)
  if (resizeFrame) {
    window.cancelAnimationFrame(resizeFrame)
    resizeFrame = null
  }
  if (resizeObserver) {
    resizeObserver.disconnect()
    resizeObserver = null
  }
  Object.values(charts).forEach((c) => c && c.dispose())
  charts = {}
})
</script>

<template>
  <div class="page dashboard-page">
    <div class="page-head">
      <h2 class="page-title">经营看板</h2>
      <p class="page-subtitle">收费趋势、工单分布、缴费方式与顶部核心指标（数据来自现有聚合接口）</p>
    </div>

    <!-- 时间 / 小区筛选：固定在顶部（sticky） -->
    <div class="filter-bar">
      <div class="filter-fields">
        <el-select v-model="filters.projectId" class="project-select" placeholder="全部小区" clearable @change="load">
          <el-option v-for="p in projects" :key="p.id" :label="p.name" :value="p.id" />
        </el-select>
        <div class="date-field">
          <ResponsiveDatePicker v-model="filters.startDate" type="date" value-format="YYYY-MM-DD" placeholder="开始日期" />
        </div>
        <span class="date-sep">至</span>
        <div class="date-field">
          <ResponsiveDatePicker v-model="filters.endDate" type="date" value-format="YYYY-MM-DD" placeholder="结束日期" />
        </div>
      </div>
      <div class="filter-actions">
        <el-button type="primary" :loading="loading" @click="load">查询</el-button>
        <el-button @click="resetRange">近半年</el-button>
      </div>
    </div>

    <div v-loading="loading && !!data" class="dashboard-body">
      <div v-if="loading && !data" class="metrics dashboard-metrics-skeleton" aria-label="加载中">
        <el-card v-for="i in 6" :key="i" shadow="never" class="metric-skeleton">
          <el-skeleton animated :rows="2" />
        </el-card>
      </div>
      <el-empty v-else-if="!data" description="暂无看板数据，请调整时间范围后重试" />

      <template v-if="data">
        <div class="metrics">
          <DashboardMetricCard v-for="m in metrics" :key="m.key" v-bind="m" />
        </div>

        <div class="charts">
          <DashboardChartCard
            class="chart-collection"
            title="收费趋势"
            subtitle="按月应收 / 实收 / 收费率"
            :show-legend-toggle="isMobile"
            :legend-open="legendOpen.collection"
            @toggle-legend="toggleLegend('collection')"
          >
            <div ref="collectionRef" class="chart" />
          </DashboardChartCard>

          <DashboardChartCard
            title="工单分布"
            :subtitle="`已完成 / 未完成（共 ${data.orders?.overall?.total ?? 0} 单）`"
            :show-legend-toggle="isMobile"
            :legend-open="legendOpen.order"
            @toggle-legend="toggleLegend('order')"
          >
            <div ref="orderRef" class="chart" />
          </DashboardChartCard>

          <DashboardChartCard
            title="缴费方式"
            subtitle="成功支付金额按渠道分布"
            :show-legend-toggle="isMobile"
            :legend-open="legendOpen.payment"
            @toggle-legend="toggleLegend('payment')"
          >
            <div v-show="paymentRows.length" ref="paymentRef" class="chart" />
            <el-empty v-if="!paymentRows.length" description="暂无缴费方式数据" :image-size="60" class="chart-empty" />
          </DashboardChartCard>
        </div>
      </template>
    </div>
  </div>
</template>

<style scoped>
.page { display: flex; flex-direction: column; gap: var(--pms-spacing-16); }

/* 固定顶部筛选栏 */
.filter-bar {
  position: sticky;
  top: var(--pms-header-height);
  z-index: 30;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--pms-spacing-8);
  flex-wrap: wrap;
  padding: var(--pms-spacing-12);
  background: rgba(255, 255, 255, 0.94);
  backdrop-filter: saturate(180%) blur(10px);
  border: 1px solid var(--pms-color-border);
  border-radius: var(--pms-radius-lg);
  box-shadow: var(--pms-shadow-sm);
}
.filter-fields {
  display: flex;
  align-items: center;
  gap: var(--pms-spacing-8);
  flex-wrap: wrap;
  flex: 1 1 auto;
  min-width: 0;
}
.project-select { width: 220px; }
.date-field { width: 150px; }
.date-sep { color: var(--pms-color-text-muted); font-size: var(--pms-font-size-12); }
.filter-actions {
  display: flex;
  align-items: center;
  gap: var(--pms-spacing-8);
  flex: 0 0 auto;
}

.dashboard-body { display: flex; flex-direction: column; gap: var(--pms-spacing-16); }
.metrics {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: var(--pms-spacing-16);
}
.metric-skeleton { border-radius: var(--pms-radius-lg); }
.metric-skeleton :deep(.el-card__body) { padding: var(--pms-spacing-16); }
.charts {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: var(--pms-spacing-16);
}
.chart-collection { grid-column: 1 / -1; }
.chart { width: 100%; height: 300px; }
.chart-collection .chart { height: 340px; }
.chart-empty { padding: var(--pms-spacing-24) 0; }

@media (max-width: 991.98px) {
  .metrics { grid-template-columns: repeat(2, minmax(0, 1fr)); }
  .charts { grid-template-columns: 1fr; }
  .chart-collection { grid-column: auto; }
  .chart { height: 288px; }
  .chart-collection .chart { height: 300px; }
}

@media (max-width: 767.98px) {
  .filter-bar {
    flex-direction: column;
    align-items: stretch;
    gap: var(--pms-spacing-8);
    padding: var(--pms-spacing-12);
  }
  .filter-fields {
    display: grid;
    grid-template-columns: 1fr 1fr;
    gap: var(--pms-spacing-8);
  }
  .project-select { width: 100%; grid-column: 1 / -1; }
  .date-field { width: auto; min-width: 0; }
  .date-sep { display: none; }
  .filter-actions :deep(.el-button) { flex: 1; }
  .metrics { gap: var(--pms-spacing-12); }
  .charts { gap: var(--pms-spacing-12); }
  .chart { height: 280px; }
  .chart-collection .chart { height: 300px; }
}

@media (max-width: 420px) {
  .metrics { grid-template-columns: 1fr; }
}
</style>

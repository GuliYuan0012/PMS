<script setup>
import { ref } from 'vue'
import { useBreakpoint } from '@/composables/useBreakpoint'
import { BREAKPOINTS, BREAKPOINT_LABELS, LAYOUT } from '@/config/breakpoints'
import { STATUS_MODULES, STATUS_PALETTES } from '@/config/statusPalette'
import AppGrid from '@/components/AppGrid.vue'
import AppGridItem from '@/components/AppGridItem.vue'
import AppIf from '@/components/AppIf.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import AppIcon from '@/components/AppIcon.vue'

const { width, breakpoint, isMobile, isTablet, isDesktop } = useBreakpoint()

const colors = [
  { name: '主色 primary', cssVar: '--pms-color-primary' },
  { name: '主色 hover', cssVar: '--pms-color-primary-hover' },
  { name: '主色浅底', cssVar: '--pms-color-primary-soft' },
  { name: '辅色 secondary', cssVar: '--pms-color-secondary' },
  { name: '辅色浅底', cssVar: '--pms-color-secondary-soft' },
  { name: '成功 success', cssVar: '--pms-color-success' },
  { name: '成功浅底', cssVar: '--pms-color-success-soft' },
  { name: '警告 warning', cssVar: '--pms-color-warning' },
  { name: '警告浅底', cssVar: '--pms-color-warning-soft' },
  { name: '危险 danger', cssVar: '--pms-color-danger' },
  { name: '危险浅底', cssVar: '--pms-color-danger-soft' },
  { name: '信息 info', cssVar: '--pms-color-info' }
]

const fontSizes = [
  { token: '--pms-font-size-24', label: '24 · 页面大标题' },
  { token: '--pms-font-size-20', label: '20 · 页面标题' },
  { token: '--pms-font-size-16', label: '16 · 卡片标题' },
  { token: '--pms-font-size-14', label: '14 · 正文/控件' },
  { token: '--pms-font-size-12', label: '12 · 辅助说明' }
]

const spacings = ['4', '8', '12', '16', '24']

const radii = [
  { label: 'sm 8px', token: '--pms-radius-sm' },
  { label: 'md 10px', token: '--pms-radius-md' },
  { label: 'lg 14px', token: '--pms-radius-lg' },
  { label: 'xl 18px', token: '--pms-radius-xl' },
  { label: 'pill 999px', token: '--pms-radius-pill' }
]

const shadows = [
  { label: 'shadow-sm', token: '--pms-shadow-sm' },
  { label: 'shadow-md', token: '--pms-shadow-md' },
  { label: 'shadow-lg', token: '--pms-shadow-lg' }
]

const showConditional = ref(true)
const dialogVisible = ref(false)
const loading = ref(false)
const page = ref(1)
const tableData = [
  { id: 1, no: 'BILL-2026-01', name: '物业管理费', amount: '¥1,280.00', status: 'PAID' },
  { id: 2, no: 'BILL-2026-02', name: '车位管理费', amount: '¥300.00', status: 'PENDING' },
  { id: 3, no: 'BILL-2026-03', name: '装修垃圾清运费', amount: '¥180.00', status: 'OVERDUE' }
]
const moduleOptions = Object.entries(STATUS_MODULES).map(([value, label]) => ({ value, label }))
const activeStatusModule = ref('REPAIR_ORDER')

function simulateLoading() {
  loading.value = true
  window.setTimeout(() => { loading.value = false }, 1200)
}
</script>

<template>
  <div class="design-page">
    <div class="page-head">
      <h2 class="page-title">设计规范与组件示例</h2>
      <p class="page-subtitle">
        Design Tokens（CSS 变量）+ Element Plus 主题覆盖 + 响应式栅格/条件渲染/状态徽章色板；
        断点 xs&lt;576 · sm≥576 · md≥768 · lg≥992 · xl≥1200
      </p>
    </div>

    <!-- 当前断点状态 -->
    <el-card shadow="never" class="section-card">
      <template #header>
        <div class="section-head">
          <span>当前视口与布局策略</span>
          <StatusBadge module="DEVICE" :status="isDesktop ? 'NORMAL' : isTablet ? 'REPAIRING' : 'DISABLED'"
                       :label="isDesktop ? '桌面 ≥992' : isTablet ? '平板 768~991' : '手机 <768'" />
        </div>
      </template>
      <AppGrid :cols="1" :sm="2" :lg="3" gap="12">
        <AppGridItem>
          <div class="metric">
            <span class="metric-label">当前宽度</span>
            <strong class="metric-value">{{ width }}px</strong>
            <span class="metric-hint">断点：{{ BREAKPOINT_LABELS[breakpoint] }}</span>
          </div>
        </AppGridItem>
        <AppGridItem>
          <div class="metric">
            <span class="metric-label">导航布局</span>
            <strong class="metric-value">
              {{ isDesktop ? '常驻侧栏' : isTablet ? '折叠图标栏' : '抽屉 + 单列' }}
            </strong>
            <span class="metric-hint">≥992 常驻 / 768~991 图标栏 / &lt;768 抽屉</span>
          </div>
        </AppGridItem>
        <AppGridItem>
          <div class="metric">
            <span class="metric-label">栅格断点（px）</span>
            <strong class="metric-value small">
              xs 0 · sm {{ BREAKPOINTS.sm }} · md {{ BREAKPOINTS.md }} · lg {{ BREAKPOINTS.lg }} · xl {{ BREAKPOINTS.xl }}
            </strong>
            <span class="metric-hint">JS 配置：src/config/breakpoints.js</span>
          </div>
        </AppGridItem>
      </AppGrid>

      <div class="bp-list">
        <div
          v-for="(label, key) in BREAKPOINT_LABELS"
          :key="key"
          class="bp-chip"
          :class="{ active: breakpoint === key }"
        >
          {{ label }}
        </div>
      </div>
      <p class="hint">
        布局策略常量：桌面 ≥{{ LAYOUT.sidebarMinWidth }}px，图标栏 {{ LAYOUT.railMinWidth }}~{{ LAYOUT.railMaxWidth }}px，
        抽屉 &lt;{{ LAYOUT.drawerMaxWidth + 1 }}px（实现见 App.vue / AppHeader.vue / AppSidebar.vue）
      </p>
    </el-card>

    <!-- 颜色 -->
    <el-card shadow="never" class="section-card">
      <template #header>颜色令牌（主色 / 辅色 / 语义色）</template>
      <div class="swatch-grid">
        <div v-for="c in colors" :key="c.cssVar" class="swatch-item">
          <div class="swatch" :style="{ background: `var(${c.cssVar})` }" />
          <div class="swatch-name">{{ c.name }}</div>
          <code class="token">{{ c.cssVar }}</code>
        </div>
      </div>
    </el-card>

    <!-- 字体 / 间距 / 圆角 / 阴影 -->
    <AppGrid :cols="1" :lg="2" gap="16">
      <AppGridItem>
        <el-card shadow="never" class="section-card">
          <template #header>字号（12 / 14 / 16 / 20 / 24）</template>
          <div v-for="f in fontSizes" :key="f.token" class="type-row">
            <span :style="{ fontSize: `var(${f.token})` }">{{ f.label }}</span>
            <code class="token">{{ f.token }}</code>
          </div>
          <p class="hint">字体族：PingFang SC / Microsoft YaHei / 系统无衬线；等宽用于配置键/令牌。</p>
        </el-card>
      </AppGridItem>
      <AppGridItem>
        <el-card shadow="never" class="section-card">
          <template #header>间距（4 / 8 / 12 / 16 / 24）</template>
          <div class="space-list">
            <div v-for="s in spacings" :key="s" class="space-row">
              <span class="space-box" :style="{ width: `var(--pms-spacing-${s})` }" />
              <code class="token">--pms-spacing-{{ s }} = {{ s }}px</code>
            </div>
          </div>
        </el-card>
      </AppGridItem>
      <AppGridItem>
        <el-card shadow="never" class="section-card">
          <template #header>圆角</template>
          <div class="radius-list">
            <div v-for="r in radii" :key="r.token" class="radius-item">
              <div class="radius-box" :style="{ borderRadius: `var(${r.token})` }" />
              <code class="token">{{ r.label }} · {{ r.token }}</code>
            </div>
          </div>
        </el-card>
      </AppGridItem>
      <AppGridItem>
        <el-card shadow="never" class="section-card">
          <template #header>阴影</template>
          <div class="shadow-list">
            <div v-for="s in shadows" :key="s.token" class="shadow-box" :style="{ boxShadow: `var(${s.token})` }">
              <code class="token">{{ s.token }}</code>
            </div>
          </div>
        </el-card>
      </AppGridItem>
    </AppGrid>

    <!-- 栅格与条件渲染 -->
    <el-card shadow="never" class="section-card">
      <template #header>栅格与条件渲染封装</template>
      <h4 class="sub-title">AppGrid / AppGridItem（cols=1，sm=2，lg=3，gap=16）</h4>
      <AppGrid :cols="1" :sm="2" :lg="3" gap="16">
        <AppGridItem v-for="i in 6" :key="i">
          <div class="grid-demo">栅格单元 {{ i }}</div>
        </AppGridItem>
      </AppGrid>

      <h4 class="sub-title">跨列：AppGridItem :span=&quot;1&quot; lg=&quot;2&quot;</h4>
      <AppGrid :cols="1" :md="2" :lg="4" gap="12">
        <AppGridItem :span="1" :lg="2">
          <div class="grid-demo featured">跨 2 列（≥992）</div>
        </AppGridItem>
        <AppGridItem v-for="i in 2" :key="i">
          <div class="grid-demo">单元 {{ i }}</div>
        </AppGridItem>
      </AppGrid>

      <h4 class="sub-title">AppIf 条件渲染</h4>
      <div class="condition-row">
        <el-switch v-model="showConditional" active-text="when = true" inactive-text="when = false" />
        <AppIf :when="showConditional">
          <el-tag type="success" effect="plain">when=true：渲染默认插槽</el-tag>
          <template #fallback>
            <el-tag type="info" effect="plain">when=false：渲染 fallback 插槽</el-tag>
          </template>
        </AppIf>
      </div>
      <div class="condition-row">
        <AppIf :when="isDesktop">
          <el-tag type="success" effect="plain">≥992 桌面：侧栏常驻展示</el-tag>
          <template #fallback>
            <el-tag type="warning" effect="plain">
              {{ isMobile ? '<768 手机：抽屉导航 + 单列内容' : '768~991 平板：折叠图标栏' }}
            </el-tag>
          </template>
        </AppIf>
      </div>
    </el-card>

    <!-- 状态色板 -->
    <el-card shadow="never" class="section-card">
      <template #header>
        <div class="section-head">
          <span>状态徽章色板（每个状态机一套）</span>
          <el-select v-model="activeStatusModule" size="small" style="width: 150px">
            <el-option v-for="m in moduleOptions" :key="m.value" :label="m.label" :value="m.value" />
          </el-select>
        </div>
      </template>
      <AppGrid :cols="1" :lg="2" gap="16">
        <AppGridItem v-for="(states, module) in STATUS_PALETTES" :key="module">
          <div class="palette-card" :class="{ highlight: module === activeStatusModule }">
            <div class="palette-head">
              <strong>{{ STATUS_MODULES[module] }}</strong>
              <code class="token">{{ module }}</code>
            </div>
            <div class="palette-items">
              <div v-for="(meta, state) in states" :key="state" class="palette-item">
                <StatusBadge :module="module" :status="state" size="sm" />
                <code class="token">{{ state }} · {{ meta.tone }}</code>
              </div>
            </div>
          </div>
        </AppGridItem>
      </AppGrid>
      <p class="hint">映射配置：src/config/statusPalette.js；渲染组件：StatusBadge.vue（tone 颜色全部来自 CSS 变量）。</p>
    </el-card>

    <!-- 基础组件 -->
    <el-card shadow="never" class="section-card">
      <template #header>基础组件样式覆盖（原组件库，仅主题覆盖）</template>

      <h4 class="sub-title">按钮</h4>
      <div class="demo-row">
        <el-button type="primary">主按钮</el-button>
        <el-button type="success">成功</el-button>
        <el-button type="warning">警告</el-button>
        <el-button type="danger">危险</el-button>
        <el-button>默认</el-button>
        <el-button type="primary" plain>朴素</el-button>
        <el-button type="primary" round>圆角</el-button>
        <el-button type="primary" link>文字按钮</el-button>
        <el-button disabled>禁用</el-button>
        <el-button type="primary" :loading="true">加载中</el-button>
      </div>

      <h4 class="sub-title">输入</h4>
      <div class="demo-row">
        <el-input placeholder="请输入关键字" style="width: 220px" />
        <el-select placeholder="请选择状态" style="width: 180px">
          <el-option label="待受理" value="PENDING" />
          <el-option label="处理中" value="IN_PROGRESS" />
        </el-select>
        <el-input type="textarea" placeholder="多行输入" :rows="1" style="width: 260px" />
        <el-tag>默认标签</el-tag>
        <el-tag type="success" effect="plain">成功标签</el-tag>
        <el-tag type="warning">提醒</el-tag>
      </div>

      <h4 class="sub-title">表格 / 卡片</h4>
      <AppGrid :cols="1" :lg="2" gap="16">
        <AppGridItem>
          <el-table :data="tableData" stripe>
            <el-table-column prop="no" label="单号" min-width="140" />
            <el-table-column prop="name" label="收费项目" min-width="150" />
            <el-table-column prop="amount" label="金额" width="110" />
            <el-table-column label="状态" width="110">
              <template #default="{ row }">
                <StatusBadge module="BILL" :status="row.status" size="sm" />
              </template>
            </el-table-column>
          </el-table>
        </AppGridItem>
        <AppGridItem>
          <el-card shadow="never" class="inner-card">
            <template #header>
              <div class="section-head">
                <span>卡片标题</span>
                <AppIcon name="chart" :size="18" />
              </div>
            </template>
            <p class="hint">卡片使用 14px 圆角、中等阴影与 16px 内边距；hover-shadow 卡片有轻微上浮。</p>
            <div class="demo-row">
              <el-button type="primary" @click="dialogVisible = true">打开弹窗</el-button>
              <el-button @click="simulateLoading">模拟加载（1.2s）</el-button>
            </div>
          </el-card>
        </AppGridItem>
      </AppGrid>

      <h4 class="sub-title">分页 / 空态 / 加载</h4>
      <div class="demo-row">
        <el-pagination v-model:current-page="page" :total="50" layout="prev, pager, next" background />
      </div>
      <div class="empty-wrap">
        <el-empty description="暂无数据" :image-size="70" />
      </div>
      <div v-loading="loading" element-loading-text="加载中..." class="loading-demo">
        加载遮罩继承圆角、主色旋转图标；按钮「模拟加载」可体验。
      </div>
    </el-card>

    <el-dialog v-model="dialogVisible" title="弹窗示例" width="440px">
      <p class="hint">弹窗圆角 14px、标题 16px、内边距 16/24px；内容区使用正文语义色。</p>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" @click="dialogVisible = false">确定</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.design-page {
  display: flex;
  flex-direction: column;
  gap: var(--pms-spacing-16);
}
.page-head { margin-bottom: var(--pms-spacing-4); }
.section-card { background: var(--pms-color-surface); }
.section-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--pms-spacing-12);
  flex-wrap: wrap;
  font-weight: var(--pms-font-weight-semibold);
}
.metric {
  display: flex;
  flex-direction: column;
  gap: var(--pms-spacing-4);
  padding: var(--pms-spacing-12);
  border-radius: var(--pms-radius-md);
  background: var(--pms-color-surface-muted);
  border: 1px solid var(--pms-color-border);
  height: 100%;
}
.metric-label { font-size: var(--pms-font-size-12); color: var(--pms-color-text-muted); }
.metric-value { font-size: var(--pms-font-size-20); color: var(--pms-color-text); line-height: 1.3; }
.metric-value.small { font-size: var(--pms-font-size-14); }
.metric-hint { font-size: var(--pms-font-size-12); color: var(--pms-color-text-muted); }
.bp-list {
  display: flex;
  flex-wrap: wrap;
  gap: var(--pms-spacing-8);
  margin-top: var(--pms-spacing-16);
}
.bp-chip {
  padding: 4px 10px;
  border-radius: var(--pms-radius-pill);
  border: 1px solid var(--pms-color-border);
  background: var(--pms-color-surface);
  font-size: var(--pms-font-size-12);
  color: var(--pms-color-text-muted);
}
.bp-chip.active {
  color: var(--pms-color-primary);
  background: var(--pms-color-primary-soft);
  border-color: var(--pms-color-primary-border);
  font-weight: var(--pms-font-weight-semibold);
}
.hint { color: var(--pms-color-text-muted); font-size: var(--pms-font-size-12); margin: var(--pms-spacing-8) 0 0; }
.swatch-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(150px, 1fr));
  gap: var(--pms-spacing-12);
}
.swatch-item { min-width: 0; }
.swatch {
  height: 46px;
  border-radius: var(--pms-radius-md);
  border: 1px solid var(--pms-color-border);
  margin-bottom: var(--pms-spacing-4);
}
.swatch-name { font-size: var(--pms-font-size-12); color: var(--pms-color-text); }
.token {
  display: inline-block;
  font-family: var(--pms-font-family-mono);
  font-size: var(--pms-font-size-12);
  color: var(--pms-color-text-muted);
  word-break: break-all;
}
.type-row {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: var(--pms-spacing-8);
  padding: var(--pms-spacing-8) 0;
  border-bottom: 1px dashed var(--pms-color-divider);
}
.space-list { display: flex; flex-direction: column; gap: var(--pms-spacing-12); }
.space-row { display: flex; align-items: center; gap: var(--pms-spacing-12); }
.space-box {
  display: inline-block;
  height: 14px;
  min-width: 4px;
  border-radius: var(--pms-radius-sm);
  background: var(--pms-color-primary);
  opacity: 0.75;
}
.radius-list, .shadow-list {
  display: flex;
  flex-wrap: wrap;
  gap: var(--pms-spacing-12);
}
.radius-item { display: flex; flex-direction: column; gap: var(--pms-spacing-4); }
.radius-box {
  width: 64px;
  height: 40px;
  background: var(--pms-color-primary-soft);
  border: 1px solid var(--pms-color-primary-border);
}
.shadow-box {
  width: 128px;
  height: 58px;
  display: flex;
  align-items: center;
  justify-content: center;
  border-radius: var(--pms-radius-md);
  background: var(--pms-color-surface);
  border: 1px solid var(--pms-color-border);
}
.sub-title {
  margin: var(--pms-spacing-16) 0 var(--pms-spacing-8);
  font-size: var(--pms-font-size-14);
  color: var(--pms-color-text-secondary);
  font-weight: var(--pms-font-weight-semibold);
}
.grid-demo {
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 58px;
  padding: var(--pms-spacing-12);
  border-radius: var(--pms-radius-md);
  background: var(--pms-color-surface-muted);
  border: 1px dashed var(--pms-color-border-strong);
  color: var(--pms-color-text-secondary);
  font-size: var(--pms-font-size-14);
  text-align: center;
}
.grid-demo.featured {
  background: var(--pms-color-primary-soft);
  border-color: var(--pms-color-primary-border);
  color: var(--pms-color-primary);
}
.condition-row {
  display: flex;
  align-items: center;
  gap: var(--pms-spacing-12);
  flex-wrap: wrap;
  margin-top: var(--pms-spacing-8);
}
.palette-card {
  padding: var(--pms-spacing-12);
  border-radius: var(--pms-radius-md);
  border: 1px solid var(--pms-color-border);
  background: var(--pms-color-surface-muted);
  height: 100%;
}
.palette-card.highlight {
  border-color: var(--pms-color-primary-border);
  background: var(--pms-color-primary-soft);
}
.palette-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--pms-spacing-8);
  margin-bottom: var(--pms-spacing-8);
  flex-wrap: wrap;
  font-size: var(--pms-font-size-14);
}
.palette-items {
  display: flex;
  flex-wrap: wrap;
  gap: var(--pms-spacing-8);
}
.palette-item {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 2px;
}
.demo-row {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: var(--pms-spacing-8);
  margin-bottom: var(--pms-spacing-8);
}
.inner-card { height: 100%; }
.empty-wrap {
  margin: var(--pms-spacing-8) 0;
  border: 1px dashed var(--pms-color-border);
  border-radius: var(--pms-radius-md);
  background: var(--pms-color-surface-muted);
}
.loading-demo {
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 86px;
  padding: var(--pms-spacing-16);
  border-radius: var(--pms-radius-md);
  background: var(--pms-color-surface-muted);
  border: 1px solid var(--pms-color-border);
  color: var(--pms-color-text-muted);
  font-size: var(--pms-font-size-12);
  text-align: center;
}
</style>

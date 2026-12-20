<script setup>
import { computed, onMounted, ref } from 'vue'
import { checkConsistency } from '@/api/consistency'
import { formatDateTime } from '@/utils/format'

const loading = ref(true)
const error = ref(false)
const data = ref(null)

async function load() {
  loading.value = true
  error.value = false
  try {
    data.value = await checkConsistency()
  } catch {
    error.value = true
  } finally {
    loading.value = false
  }
}

const checks = computed(() => data.value?.checks || [])
const issues = computed(() => data.value?.issues || [])
const summary = computed(() => ({
  totalChecks: data.value?.totalChecks ?? 0,
  passedChecks: data.value?.passedChecks ?? 0,
  failedChecks: data.value?.failedChecks ?? 0,
  totalIssues: data.value?.totalIssues ?? 0
}))

onMounted(load)
</script>

<template>
  <div class="page">
    <div class="page-head head-row">
      <div>
        <h2 class="page-title">数据一致性校验</h2>
        <p class="page-subtitle">
          只读巡检 · 8 项跨表校验（账单/流水、工单/日志、评分/评价、房屋/住户/合同、车位/车辆、余额/流水、巡检/工单、软删小区/楼栋）
        </p>
      </div>
      <el-button type="primary" plain :loading="loading" @click="load">重新校验</el-button>
    </div>

    <div v-loading="loading" class="content">
      <el-skeleton v-if="loading" :rows="6" animated />

      <el-empty v-else-if="error" description="一致性校验暂时无法完成">
        <el-button type="primary" plain @click="load">重试</el-button>
      </el-empty>

      <template v-else-if="data">
        <div class="summary-grid">
          <div class="summary-card">
            <span class="sc-label">检查项</span>
            <strong class="sc-value">{{ summary.totalChecks }}</strong>
          </div>
          <div class="summary-card is-success">
            <span class="sc-label">通过</span>
            <strong class="sc-value">{{ summary.passedChecks }}</strong>
          </div>
          <div class="summary-card" :class="{ 'is-danger': summary.failedChecks > 0 }">
            <span class="sc-label">异常检查项</span>
            <strong class="sc-value">{{ summary.failedChecks }}</strong>
          </div>
          <div class="summary-card" :class="{ 'is-warning': summary.totalIssues > 0 }">
            <span class="sc-label">不一致记录</span>
            <strong class="sc-value">{{ summary.totalIssues }}</strong>
          </div>
        </div>

        <el-card shadow="never">
          <template #header>
            <div class="section-head">
              <span>检查项</span>
              <span class="section-hint">
                {{ summary.passedChecks }} / {{ summary.totalChecks }} 项通过 · 校验时间 {{ formatDateTime(data.checkedAt) }}
              </span>
            </div>
          </template>
          <div class="checks-grid">
            <div
              v-for="c in checks"
              :key="c.key"
              class="check-item"
              :class="{ 'is-failed': !c.passed }"
            >
              <div class="ci-top">
                <span class="ci-name">{{ c.name }}</span>
                <el-tag
                  size="small"
                  :type="c.passed ? 'success' : 'danger'"
                  effect="plain"
                  round
                >
                  {{ c.passed ? '通过' : `${c.issueCount} 项异常` }}
                </el-tag>
              </div>
              <p class="ci-desc">{{ c.description }}</p>
            </div>
          </div>
        </el-card>

        <el-card shadow="never">
          <template #header>
            <div class="section-head">
              <span>不一致清单</span>
              <el-tag :type="issues.length ? 'danger' : 'success'" effect="plain" round>
                {{ issues.length }} 条
              </el-tag>
            </div>
          </template>
          <el-empty v-if="!issues.length" description="未发现不一致数据" :image-size="64" />
          <div v-else class="issue-list">
            <div
              v-for="(it, i) in issues"
              :key="`${it.checkKey}-${it.type}-${it.bizId}-${i}`"
              class="issue-item"
            >
              <div class="ii-head">
                <el-tag size="small" type="danger" effect="plain">{{ it.checkName }}</el-tag>
                <code class="ii-type">{{ it.type }}</code>
                <span v-if="it.bizId !== null && it.bizId !== undefined" class="ii-biz">#{{ it.bizId }}</span>
              </div>
              <p class="ii-msg">{{ it.message }}</p>
            </div>
          </div>
        </el-card>
      </template>
    </div>
  </div>
</template>

<style scoped>
.page { display: flex; flex-direction: column; gap: var(--pms-spacing-16); }
.head-row { display: flex; align-items: flex-start; justify-content: space-between; gap: var(--pms-spacing-12); flex-wrap: wrap; }
.content { display: flex; flex-direction: column; gap: var(--pms-spacing-16); }
.summary-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: var(--pms-spacing-12);
}
.summary-card {
  display: flex;
  flex-direction: column;
  gap: var(--pms-spacing-4);
  padding: var(--pms-spacing-16);
  border: 1px solid var(--pms-color-border);
  border-radius: var(--pms-radius-lg);
  background: var(--pms-color-surface);
}
.sc-label { color: var(--pms-color-text-muted); font-size: var(--pms-font-size-12); }
.sc-value { font-size: var(--pms-font-size-24); line-height: 1.2; color: var(--pms-color-text); font-variant-numeric: tabular-nums; }
.summary-card.is-success .sc-value { color: var(--pms-color-success); }
.summary-card.is-danger .sc-value { color: var(--pms-color-danger); }
.summary-card.is-warning .sc-value { color: var(--pms-color-warning); }
.section-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: var(--pms-spacing-8);
  flex-wrap: wrap;
  font-size: var(--pms-font-size-16);
  font-weight: var(--pms-font-weight-semibold);
  color: var(--pms-color-text);
}
.section-hint {
  color: var(--pms-color-text-muted);
  font-size: var(--pms-font-size-12);
  font-weight: var(--pms-font-weight-regular);
}
.checks-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: var(--pms-spacing-12);
}
.check-item {
  padding: var(--pms-spacing-12);
  border: 1px solid var(--pms-color-border);
  border-radius: var(--pms-radius-md);
  background: var(--pms-color-surface);
}
.check-item.is-failed { border-color: var(--pms-color-danger-border, #fecaca); background: var(--pms-color-danger-soft, #fff5f5); }
.ci-top { display: flex; align-items: center; justify-content: space-between; gap: var(--pms-spacing-8); }
.ci-name { font-size: var(--pms-font-size-14); font-weight: var(--pms-font-weight-semibold); color: var(--pms-color-text); }
.ci-desc { margin: var(--pms-spacing-4) 0 0; color: var(--pms-color-text-muted); font-size: var(--pms-font-size-12); line-height: var(--pms-line-height-base); }
.issue-list { display: flex; flex-direction: column; gap: var(--pms-spacing-8); }
.issue-item {
  padding: var(--pms-spacing-12);
  border: 1px solid var(--pms-color-border);
  border-radius: var(--pms-radius-md);
  background: var(--pms-color-surface);
}
.ii-head { display: flex; align-items: center; gap: var(--pms-spacing-8); flex-wrap: wrap; }
.ii-type { color: var(--pms-color-text-muted); font-size: var(--pms-font-size-12); }
.ii-biz { color: var(--pms-color-text-muted); font-size: var(--pms-font-size-12); margin-left: auto; }
.ii-msg { margin: var(--pms-spacing-8) 0 0; color: var(--pms-color-text-secondary); font-size: var(--pms-font-size-14); line-height: var(--pms-line-height-base); word-break: break-word; }

@media (max-width: 991.98px) {
  .summary-grid { grid-template-columns: repeat(2, minmax(0, 1fr)); }
}
@media (max-width: 767.98px) {
  .checks-grid { grid-template-columns: 1fr; }
  .summary-card { padding: var(--pms-spacing-12); }
  .sc-value { font-size: var(--pms-font-size-20); }
}
</style>

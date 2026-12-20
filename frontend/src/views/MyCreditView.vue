<script setup>
import { onMounted, ref } from 'vue'
import { fetchMyScore } from '@/api/repair'
import CreditInfoCard from '@/components/CreditInfoCard.vue'
import CreditDimensionBars from '@/components/CreditDimensionBars.vue'

/**
 * 我的信用：只调用 /api/me/score（后端以登录人 principal 查询），不接收用户ID参数，
 * 不提供查看他人分数的入口；页面对分数标注“仅本人可见”。
 */
const loading = ref(true)
const error = ref(false)
const data = ref(null)

async function load() {
  loading.value = true
  error.value = false
  try {
    data.value = await fetchMyScore()
    if (!data.value) error.value = true
  } catch {
    error.value = true
  } finally {
    loading.value = false
  }
}

onMounted(load)
</script>

<template>
  <el-skeleton v-if="loading" :rows="4" animated />
  <el-empty v-else-if="error || !data" description="信用信息暂时无法加载">
    <el-button type="primary" plain @click="load">重新加载</el-button>
  </el-empty>
  <div v-else class="credit-view">
    <CreditInfoCard
      :score="data.score"
      :level="data.level"
      :suggestion="data.suggestion"
    />

    <el-card shadow="never" class="dims-card">
      <template #header>
        <div class="dims-head">
          <span>五维度得分</span>
          <span class="dims-hint">满分 100 · 仅本人可见</span>
        </div>
      </template>
      <CreditDimensionBars :dimensions="data.dimensions || []" />
    </el-card>
  </div>
</template>

<style scoped>
.credit-view {
  display: flex;
  flex-direction: column;
  gap: var(--pms-spacing-16);
}
.dims-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: var(--pms-spacing-8);
  flex-wrap: wrap;
  font-size: var(--pms-font-size-16);
  font-weight: var(--pms-font-weight-semibold);
  color: var(--pms-color-text);
}
.dims-hint {
  color: var(--pms-color-text-muted);
  font-size: var(--pms-font-size-12);
  font-weight: var(--pms-font-weight-regular);
}
</style>

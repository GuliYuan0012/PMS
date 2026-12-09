<script setup>
import { onMounted, ref } from 'vue'
import { fetchMyScore } from '@/api/repair'

const loading = ref(true)
const data = ref(null)

onMounted(async () => {
  try {
    data.value = await fetchMyScore()
  } finally {
    loading.value = false
  }
})

function statusOf(v) {
  if (v >= 85) return 'success'
  if (v >= 60) return ''
  return 'exception'
}
</script>

<template>
  <el-skeleton v-if="loading" :rows="6" animated />
  <div v-else-if="data" class="page">
    <el-card shadow="never">
      <div class="summary">
        <div>
          <div class="label">我的信用分</div>
          <div class="score">{{ data.score }}</div>
        </div>
        <el-tag effect="dark" size="large" round>{{ data.level }}</el-tag>
      </div>
      <el-alert
        type="warning"
        :closable="false"
        show-icon
        class="tip"
        :title="'最该改进：' + data.suggestion"
      />
    </el-card>

    <el-card shadow="never">
      <template #header>五维度得分</template>
      <div v-for="d in data.dimensions" :key="d.key" class="dim">
        <span class="dim-label">{{ d.label }}</span>
        <el-progress
          :percentage="d.value"
          :status="statusOf(d.value)"
          :stroke-width="14"
          class="dim-bar"
        />
      </div>
    </el-card>
  </div>
</template>

<style scoped>
.page { display: flex; flex-direction: column; gap: 16px; }
.summary { display: flex; align-items: center; justify-content: space-between; }
.label { color: #909399; font-size: 13px; }
.score { font-size: 40px; font-weight: 700; color: #409eff; line-height: 1.2; }
.tip { margin-top: 16px; }
.dim { display: flex; align-items: center; gap: 16px; margin-bottom: 14px; }
.dim-label { width: 96px; color: #606266; font-size: 14px; }
.dim-bar { flex: 1; }
</style>
<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { getRankingConfig, updateRankingConfig } from '@/api/ranking'
import PageGuide from '@/components/PageGuide.vue'

const dims = [
  { key: 'rating', label: '评分质量' },
  { key: 'sample', label: '样本充分度' },
  { key: 'completion', label: '完成率' },
  { key: 'speed', label: '处理时效' },
  { key: 'reputation', label: '口碑' }
]

const weights = reactive({ rating: 30, sample: 20, completion: 20, speed: 15, reputation: 15 })
const loading = ref(false)
const saving = ref(false)

const total = computed(() => dims.reduce((s, d) => s + Number(weights[d.key] || 0), 0))
const valid = computed(() => Math.abs(total.value - 100) < 1e-6)

async function load() {
  loading.value = true
  try {
    const cfg = await getRankingConfig()
    dims.forEach((d) => {
      const v = cfg[`weight.dim.${d.key}`]
      if (v !== undefined) weights[d.key] = Math.round(Number(v) * 100)
    })
  } finally {
    loading.value = false
  }
}

async function save() {
  if (!valid.value) return
  saving.value = true
  try {
    const payload = {}
    dims.forEach((d) => (payload[d.key] = Number(weights[d.key]) / 100))
    await updateRankingConfig(payload)
    ElMessage.success('已保存，并触发全量重算')
  } finally {
    saving.value = false
  }
}

onMounted(load)
</script>

<template>
  <div class="page">
    <PageGuide />
    <div class="page-head">
      <h2 class="page-title">排名配置</h2>
      <p class="page-subtitle">调整五维权重，合计需为 100%</p>
    </div>
    <el-alert
      type="info"
      :closable="false"
      show-icon
      title="五维权重之和必须为 100%；保存后立即触发全量重算。"
    />
    <el-card v-loading="loading" shadow="never">
      <div v-for="d in dims" :key="d.key" class="row">
        <span class="label">{{ d.label }}</span>
        <el-slider v-model="weights[d.key]" :min="0" :max="100" :step="5" class="slider" />
        <span class="value">{{ weights[d.key] }}%</span>
      </div>
      <div class="total" :class="{ invalid: !valid }">
        合计：{{ total }}%<span v-if="!valid">（必须等于 100%）</span>
      </div>
      <el-button type="primary" :disabled="!valid" :loading="saving" @click="save">保存并重算</el-button>
    </el-card>
  </div>
</template>

<style scoped>
.page { display: flex; flex-direction: column; gap: 16px; }
.row { display: flex; align-items: center; gap: 16px; margin-bottom: 12px; }
.label { width: 96px; color: #606266; }
.slider { flex: 1; }
.value { width: 48px; text-align: right; color: #303133; }
.total { margin: 8px 0 16px; font-weight: 600; }
.total.invalid { color: #f56c6c; }
</style>
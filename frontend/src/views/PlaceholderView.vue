<script setup>
import { computed } from 'vue'
import { useRoute } from 'vue-router'
import PageGuide from '@/components/PageGuide.vue'

const route = useRoute()
const title = computed(() => route.meta?.title || '页面')
</script>

<template>
  <div class="placeholder-page">
    <PageGuide />
    <el-card shadow="never">
      <h2 class="title">{{ title }}</h2>
      <p class="hint">该页面为骨架占位，业务功能将在后续课程实现。</p>
      <el-tag type="info" effect="plain">当前路由：{{ route.path }}</el-tag>
    </el-card>
  </div>
</template>

<style scoped>
.placeholder-page { display: flex; flex-direction: column; gap: var(--pms-spacing-12); }
.title {
  margin: 0 0 8px;
  font-size: 18px;
}
.hint {
  color: #909399;
  font-size: 14px;
  margin-bottom: 12px;
}
</style>
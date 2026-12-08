<script setup>
defineProps({
  status: {
    type: String,
    required: true,
    validator: (v) => ['loading', 'up', 'down'].includes(v)
  },
  title: {
    type: String,
    required: true
  }
})
</script>

<template>
  <el-card shadow="never" class="status-card">
    <div class="status-row">
      <el-tag v-if="status === 'up'" type="success" effect="dark" round>已连接</el-tag>
      <el-tag v-else-if="status === 'down'" type="danger" effect="dark" round>未连接</el-tag>
      <el-tag v-else type="info" effect="dark" round>检测中</el-tag>
      <span class="status-title">{{ title }}</span>
    </div>
    <slot />
  </el-card>
</template>

<style scoped>
.status-row {
  display: flex;
  align-items: center;
  gap: 12px;
}
.status-title {
  font-size: 16px;
  font-weight: 600;
}
</style>

<script setup>
import { onMounted, ref } from 'vue'
import { fetchMyScore } from '@/api/repair'
import CreditInfoCard from '@/components/CreditInfoCard.vue'

/**
 * 我的信用：只调用 /api/me/score（后端以登录人 principal 查询），不接收用户ID参数，
 * 不提供查看他人分数的入口；页面只展示等级徽章与一句话建议。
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
  <el-skeleton v-if="loading" :rows="2" animated />
  <el-empty v-else-if="error || !data" description="信用信息暂时无法加载">
    <el-button type="primary" plain @click="load">重新加载</el-button>
  </el-empty>
  <div v-else class="credit-view">
    <CreditInfoCard
      :level="data.level"
      :suggestion="data.suggestion"
    />
  </div>
</template>

<style scoped>
.credit-view {
  display: flex;
  flex-direction: column;
}
</style>

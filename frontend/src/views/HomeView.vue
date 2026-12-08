<script setup>
import { onMounted, ref } from 'vue'
import { getHealth } from '@/api/health'
import StatusCard from '@/components/StatusCard.vue'
import { formatDateTime } from '@/utils'

const status = ref('loading')
const serverTime = ref('')

async function check() {
  status.value = 'loading'
  try {
    const data = await getHealth()
    serverTime.value = data?.time || ''
    status.value = 'up'
  } catch {
    serverTime.value = ''
    status.value = 'down'
  }
}

onMounted(check)
</script>

<template>
  <div class="home">
    <StatusCard :status="status" :title="status === 'up' ? '后端已连接（Spring Boot 4.1.3）' : status === 'down' ? '后端未连接' : '正在检测后端连接…'">
      <p v-if="status === 'up'" class="hint">
        服务时间：{{ formatDateTime(serverTime) }}
      </p>
      <p v-else-if="status === 'down'" class="hint">
        请确认后端已在 8080 端口启动，再点击「重新检测」。
      </p>
      <el-button class="retry" size="small" :loading="status === 'loading'" @click="check">
        重新检测
      </el-button>
    </StatusCard>

    <el-alert
      class="tip"
      type="info"
      :closable="false"
      show-icon
      title="骨架阶段"
      description="当前仅有健康检查接口，业务页面将在后续课程中逐步补充。"
    />
  </div>
</template>

<style scoped>
.home {
  display: flex;
  flex-direction: column;
  gap: 16px;
}
.hint {
  margin: 12px 0 0;
  color: #606266;
  font-size: 14px;
}
.retry {
  margin-top: 16px;
}
.tip {
  margin-top: 8px;
}
</style>

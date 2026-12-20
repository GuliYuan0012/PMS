<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { listTasks, submitRecord } from '@/api/inspection'
import request from '@/api/request'
import { useSubmitGuard } from '@/composables/useSubmitGuard'
import { formatDateTime } from '@/utils/format'
import AppIcon from '@/components/AppIcon.vue'
import ImageUploader from '@/components/ImageUploader.vue'

const route = useRoute()
const router = useRouter()

const taskId = Number(route.query.taskId) || 0
const planId = ref(Number(route.query.planId) || 0)
const task = ref(null)
const loading = ref(true)
const taskMissing = ref(false)

const form = reactive({
  result: 'NORMAL',
  abnormalDesc: '',
  images: []
})

const RESULT_OPTIONS = [
  { value: 'NORMAL', label: '正常' },
  { value: 'ABNORMAL', label: '异常' }
]

const isAbnormal = computed(() => form.result === 'ABNORMAL')
const canSubmit = computed(() => Boolean(taskId) && Boolean(planId.value) && !taskMissing.value)
const taskSummary = computed(() => {
  if (task.value) {
    const target = task.value.device_name || task.value.area || ''
    return `${task.value.plan_name || '巡检任务'}${target ? ` · ${target}` : ''}`
  }
  return taskId ? `巡检任务 #${taskId}` : '巡检任务'
})
const plannedTime = computed(() => (task.value ? formatDateTime(task.value.planned_at) : ''))

async function loadTask() {
  loading.value = true
  taskMissing.value = false
  if (!taskId) {
    taskMissing.value = true
    loading.value = false
    return
  }
  let loaded = false
  try {
    const all = []
    let current = 1
    let totalCount = 0
    while (current <= 50) {
      const data = await listTasks({ page: current, pageSize: 50, status: 'PENDING' })
      const rows = data.list || []
      all.push(...rows)
      totalCount = Number(data.total || all.length)
      if (all.length >= totalCount || !rows.length) break
      current += 1
    }
    const found = all.find((item) => Number(item.id) === taskId)
    loaded = true
    if (found) {
      task.value = found
      planId.value = Number(found.plan_id)
    } else {
      taskMissing.value = true
    }
  } catch {
    // 网络异常时允许依赖路由带入的 planId 重试提交，由后端做最终校验
    if (!planId.value) taskMissing.value = true
  } finally {
    loading.value = false
    if (loaded && !task.value) taskMissing.value = true
  }
}

async function uploadImages() {
  const urls = []
  for (const file of form.images) {
    const fd = new FormData()
    fd.append('file', file)
    const data = await request.post('/uploads/image', fd, {
      params: { businessType: 'INSPECTION' }
    })
    if (!data?.url) throw new Error('图片上传失败')
    urls.push(data.url)
  }
  return urls
}

const { submitting, run: runSubmit } = useSubmitGuard(async () => {
  if (taskMissing.value) {
    ElMessage.warning('巡检任务不存在或已提交')
    return
  }
  if (!form.result) {
    ElMessage.warning('请选择巡检结果')
    return
  }
  if (form.result === 'ABNORMAL' && !form.abnormalDesc.trim()) {
    ElMessage.warning('巡检结果为异常时，请填写异常描述')
    return
  }
  if (!planId.value) {
    ElMessage.warning('缺少巡检计划信息，请返回重试')
    return
  }
  const images = await uploadImages()
  const r = await submitRecord({
    planId: Number(planId.value),
    taskId,
    result: form.result,
    abnormalDesc: form.result === 'ABNORMAL' ? form.abnormalDesc.trim() : null,
    images
  })
  if (r?.repair_order_id) {
    ElMessage.success(`巡检已提交，已生成工单 #${r.repair_order_id}`)
  } else {
    ElMessage.success('巡检已提交')
  }
  router.replace('/admin/inspections')
})

function submit() {
  return runSubmit()
}

onMounted(loadTask)
</script>

<template>
  <div class="submit-page">
    <div class="submit-head">
      <button type="button" class="back-link" @click="router.push('/admin/inspections')">
        <AppIcon name="chevron-left" :size="18" />今日巡检
      </button>
      <h2 class="page-title">巡检提交</h2>
      <p class="page-subtitle">{{ taskSummary }}<template v-if="plannedTime"> · 计划时间 {{ plannedTime }}</template></p>
    </div>

    <el-skeleton v-if="loading" :rows="4" animated />

    <el-empty
      v-else-if="taskMissing"
      description="巡检任务不存在或已提交"
      :image-size="80"
    >
      <el-button type="primary" @click="router.replace('/admin/inspections')">返回今日巡检</el-button>
    </el-empty>

    <template v-else>
      <section class="field">
        <div class="field__label"><span class="required">*</span>巡检结果</div>
        <div class="result-options" role="radiogroup" aria-label="巡检结果">
          <button
            v-for="option in RESULT_OPTIONS"
            :key="option.value"
            type="button"
            role="radio"
            :aria-checked="form.result === option.value"
            class="result-option"
            :class="{ 'is-active': form.result === option.value, 'is-abnormal': option.value === 'ABNORMAL' }"
            @click="form.result = option.value"
          >{{ option.label }}</button>
        </div>
        <p class="abnormal-hint" :class="{ 'is-active': isAbnormal }">
          <AppIcon name="bulb" :size="16" />
          异常结果将生成工单，请填写异常描述。
        </p>
      </section>

      <section class="field">
        <div class="field__label">异常描述 <span v-if="isAbnormal" class="required">*</span></div>
        <el-input
          v-model="form.abnormalDesc"
          type="textarea"
          :rows="3"
          maxlength="500"
          show-word-limit
          placeholder="异常时必填，描述具体异常现象"
        />
      </section>

      <section class="field">
        <div class="field__label">现场图片</div>
        <ImageUploader v-model="form.images" :max="9" :max-size-mb="2" />
        <p class="field__hint">选填，最多 9 张，单张不超过 2MB</p>
      </section>

      <div class="submit-actions">
        <el-button @click="router.push('/admin/inspections')">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submit">提交巡检</el-button>
      </div>
    </template>
  </div>
</template>

<style scoped>
.submit-page {
  display: flex;
  flex-direction: column;
  gap: var(--pms-spacing-16);
  width: 100%;
  max-width: 720px;
  margin: 0 auto;
}
.submit-head {
  display: flex;
  flex-direction: column;
  gap: var(--pms-spacing-4);
}
.back-link {
  display: inline-flex;
  align-items: center;
  gap: 2px;
  align-self: flex-start;
  padding: 0;
  border: 0;
  background: transparent;
  color: var(--pms-color-text-muted);
  font-size: var(--pms-font-size-14);
  cursor: pointer;
}
.back-link:hover {
  color: var(--pms-color-primary);
}
.field {
  display: flex;
  flex-direction: column;
  gap: var(--pms-spacing-8);
  width: 100%;
}
.field__label {
  color: var(--pms-color-text);
  font-size: var(--pms-font-size-14);
  font-weight: var(--pms-font-weight-semibold);
}
.required {
  margin-left: 2px;
  color: var(--pms-color-danger);
}
.field__hint {
  margin: 0;
  color: var(--pms-color-text-muted);
  font-size: var(--pms-font-size-12);
}
.result-options {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: var(--pms-spacing-12);
}
.result-option {
  min-height: 52px;
  border: 1px solid var(--pms-color-border);
  border-radius: var(--pms-radius-md);
  background: var(--pms-color-surface);
  color: var(--pms-color-text-secondary);
  font-size: var(--pms-font-size-16);
  font-weight: var(--pms-font-weight-medium);
  cursor: pointer;
  transition: border-color var(--pms-transition-fast), background var(--pms-transition-fast), color var(--pms-transition-fast);
}
.result-option:hover {
  border-color: var(--pms-color-primary-border);
}
.result-option.is-active {
  border-color: var(--pms-color-primary);
  background: var(--pms-color-primary-soft);
  color: var(--pms-color-primary);
}
.result-option.is-abnormal.is-active {
  border-color: var(--pms-color-warning);
  background: var(--pms-color-warning-soft);
  color: var(--pms-color-warning);
}
.abnormal-hint {
  display: flex;
  align-items: center;
  gap: var(--pms-spacing-4);
  margin: 0;
  padding: var(--pms-spacing-8) var(--pms-spacing-12);
  border-radius: var(--pms-radius-md);
  background: var(--pms-color-surface-muted);
  color: var(--pms-color-text-muted);
  font-size: var(--pms-font-size-12);
  line-height: 1.5;
}
.abnormal-hint.is-active {
  background: var(--pms-color-warning-soft);
  color: var(--pms-color-warning);
}
.submit-actions {
  display: flex;
  justify-content: flex-end;
  gap: var(--pms-spacing-8);
  flex-wrap: wrap;
}
@media (max-width: 767.98px) {
  .submit-page { max-width: none; }
  .submit-actions :deep(.el-button) { flex: 1; }
}
</style>

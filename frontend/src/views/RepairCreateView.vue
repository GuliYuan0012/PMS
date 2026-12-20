<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { myHouses } from '@/api/visitor'
import { createRepairOrder } from '@/api/repair'
import { uploadAttachment } from '@/api/attachment'
import { useSubmitGuard } from '@/composables/useSubmitGuard'
import { ORDER_URGENCY, label } from '@/utils/labels'
import AppIcon from '@/components/AppIcon.vue'
import ImageUploader from '@/components/ImageUploader.vue'
import RepairTypePicker from '@/components/RepairTypePicker.vue'
import ResponsiveDatePicker from '@/components/ResponsiveDatePicker.vue'

const router = useRouter()

const form = reactive({
  houseId: null,
  category: '',
  description: '',
  urgency: 'NORMAL',
  images: []
})
const houses = ref([])
const visitTime = ref('ASAP')
const customVisitAt = ref('')
const showMore = ref(false)

const VISIT_OPTIONS = [
  { value: 'ASAP', label: '尽快' },
  { value: 'TODAY', label: '今天' },
  { value: 'TOMORROW', label: '明天' },
  { value: 'CUSTOM', label: '选时间' }
]

const urgencyOptions = ['NORMAL', 'EMERGENCY']
const minVisitDate = new Date()

const visitHint = computed(() => {
  if (visitTime.value === 'ASAP') return '物业收到后会尽快安排联系'
  if (visitTime.value === 'TODAY') return '希望今天上门处理'
  if (visitTime.value === 'TOMORROW') return '希望明天上门处理'
  return '选择具体的上门日期和时间'
})

const houseLabel = (house) =>
  `${house.building_no || ''} ${house.unit_no || ''}单元 ${house.room_no || ''}`
    .replace(/\s+/g, ' ')
    .trim() || `房屋 #${house.id}`

async function loadHouses() {
  try {
    const data = await myHouses()
    houses.value = Array.isArray(data) ? data : []
    if (houses.value.length) {
      form.houseId = houses.value[0].id
    }
  } catch {
    houses.value = []
  }
}

function disabledVisitDate(date) {
  const today = new Date()
  today.setHours(0, 0, 0, 0)
  return date.getTime() < today.getTime()
}

function expectedVisitText() {
  const option = VISIT_OPTIONS.find((item) => item.value === visitTime.value)
  if (visitTime.value === 'CUSTOM') {
    return customVisitAt.value ? customVisitAt.value.replace('T', ' ') : ''
  }
  return option ? option.label : ''
}

const { submitting, run: runSubmit } = useSubmitGuard(async () => {
  if (!form.category) {
    ElMessage.warning('请选择报修类型')
    return
  }
  if (!form.description.trim()) {
    ElMessage.warning('请用一句话描述问题')
    return
  }
  if (visitTime.value === 'CUSTOM') {
    if (!customVisitAt.value) {
      ElMessage.warning('请选择期望上门时间')
      return
    }
    const visitDate = new Date(String(customVisitAt.value).replace(' ', 'T'))
    if (Number.isNaN(visitDate.getTime()) || visitDate.getTime() < Date.now()) {
      ElMessage.warning('请选择晚于现在的时间')
      return
    }
  }
  if (!form.houseId) {
    ElMessage.warning('还没有可报修的房屋，请联系物业绑定')
    return
  }

  // 不改后端必填校验：仍提交 houseId/category/description；期望上门时间映射到现有 description 字段
  const expected = expectedVisitText()
  const description = `${form.description.trim()}（期望上门：${expected}）`.slice(0, 500)
  const created = await createRepairOrder({
    houseId: Number(form.houseId),
    category: form.category,
    description,
    urgency: form.urgency
  })

  let failed = 0
  if (form.images.length && created?.id) {
    for (const file of form.images) {
      try {
        await uploadAttachment(file, 'REPAIR_ORDER', created.id)
      } catch {
        failed += 1
      }
    }
  } else if (form.images.length) {
    failed = form.images.length
  }

  ElMessage.success('已提交，物业会尽快联系你')
  if (failed) {
    ElMessage.warning(`有 ${failed} 张图片上传失败，不影响报修受理`)
  }
  router.replace('/my/repairs')
})

function submit() {
  return runSubmit()
}

onMounted(loadHouses)
</script>

<template>
  <div class="repair-page">
    <div class="repair-head">
      <button type="button" class="back-link" @click="router.push('/my/repairs')">
        <AppIcon name="chevron-left" :size="18" />我的报修
      </button>
      <h2 class="page-title">我要报修</h2>
      <p class="page-subtitle">选个类型，一句话说说问题，剩下的交给物业</p>
    </div>

    <section class="field">
      <div class="field__label"><span class="required">*</span>报修类型</div>
      <RepairTypePicker v-model="form.category" />
    </section>

    <section class="field">
      <div class="field__label"><span class="required">*</span>问题描述</div>
      <el-input
        v-model="form.description"
        class="description-input"
        maxlength="200"
        show-word-limit
        clearable
        placeholder="一句话描述问题，比如：厨房水管漏水"
        aria-label="问题描述"
      />
    </section>

    <section class="field">
      <div class="field__label">现场图片 <span class="optional">（选填）</span></div>
      <ImageUploader v-model="form.images" :max="6" :max-size-mb="2" />
    </section>

    <section class="field">
      <div class="field__label">期望上门时间</div>
      <div class="visit-options" role="radiogroup" aria-label="期望上门时间">
        <button
          v-for="option in VISIT_OPTIONS"
          :key="option.value"
          type="button"
          role="radio"
          :aria-checked="visitTime === option.value"
          class="visit-option"
          :class="{ 'is-active': visitTime === option.value }"
          @click="visitTime = option.value"
        >
          {{ option.label }}
        </button>
      </div>
      <p class="field__hint">{{ visitHint }}</p>
      <ResponsiveDatePicker
        v-if="visitTime === 'CUSTOM'"
        v-model="customVisitAt"
        type="datetime"
        value-format="YYYY-MM-DD HH:mm"
        placeholder="选择上门日期和时间"
        :min-date="minVisitDate"
        :disabled-date="disabledVisitDate"
        class="visit-picker"
      />
    </section>

    <section class="more-section">
      <button
        type="button"
        class="more-toggle"
        :aria-expanded="showMore"
        aria-controls="repair-more-options"
        @click="showMore = !showMore"
      >
        <span>更多选项</span>
        <AppIcon :name="showMore ? 'chevron-down' : 'chevron-right'" :size="16" />
      </button>
      <div v-if="showMore" id="repair-more-options" class="more-panel">
        <div class="field">
          <div class="field__label">紧急程度</div>
          <el-select v-model="form.urgency" style="width: 100%" aria-label="紧急程度">
            <el-option
              v-for="value in urgencyOptions"
              :key="value"
              :label="label(ORDER_URGENCY, value)"
              :value="value"
            />
          </el-select>
        </div>
        <div v-if="houses.length" class="field">
          <div class="field__label">报修房屋</div>
          <el-select v-model="form.houseId" style="width: 100%" aria-label="报修房屋">
            <el-option
              v-for="house in houses"
              :key="house.id"
              :label="houseLabel(house)"
              :value="house.id"
            />
          </el-select>
        </div>
        <p v-else class="field__hint">暂未绑定房屋，请联系物业后再报修。</p>
      </div>
    </section>

    <div class="submit-bar">
      <div class="submit-bar__inner">
        <el-button
          type="primary"
          class="submit-button"
          :loading="submitting"
          @click="submit"
        >提交报修</el-button>
      </div>
    </div>
  </div>
</template>

<style scoped>
.repair-page {
  display: flex;
  flex-direction: column;
  gap: var(--pms-spacing-24);
  width: 100%;
  max-width: 720px;
  margin: 0 auto;
  padding-bottom: 96px;
}
.repair-head {
  display: flex;
  flex-direction: column;
  gap: var(--pms-spacing-4);
}
.back-link {
  display: inline-flex;
  align-items: center;
  gap: 2px;
  align-self: flex-start;
  min-height: 36px;
  padding: 8px 0;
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
  margin-right: 3px;
  color: var(--pms-color-danger);
}
.optional {
  color: var(--pms-color-text-muted);
  font-size: var(--pms-font-size-12);
  font-weight: var(--pms-font-weight-regular);
}
.field__hint {
  margin: 0;
  color: var(--pms-color-text-muted);
  font-size: var(--pms-font-size-12);
  line-height: 1.5;
}
.description-input :deep(.el-input__wrapper) {
  min-height: 44px;
}
.description-input :deep(.el-input__inner) {
  font-size: var(--pms-font-size-16);
}
.visit-options {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: var(--pms-spacing-8);
}
.visit-option {
  min-height: 42px;
  padding: 0 var(--pms-spacing-8);
  border: 1px solid var(--pms-color-border);
  border-radius: var(--pms-radius-md);
  background: var(--pms-color-surface);
  color: var(--pms-color-text-secondary);
  font-size: var(--pms-font-size-14);
  cursor: pointer;
  transition: border-color var(--pms-transition-fast), background var(--pms-transition-fast), color var(--pms-transition-fast);
}
.visit-option:hover {
  border-color: var(--pms-color-primary-border);
}
.visit-option.is-active {
  border-color: var(--pms-color-primary);
  background: var(--pms-color-primary-soft);
  color: var(--pms-color-primary);
  font-weight: var(--pms-font-weight-medium);
}
.visit-picker {
  margin-top: var(--pms-spacing-4);
}
.more-section {
  border-top: 1px solid var(--pms-color-border);
  padding-top: var(--pms-spacing-4);
}
.more-toggle {
  display: flex;
  align-items: center;
  justify-content: space-between;
  width: 100%;
  padding: var(--pms-spacing-8) 0;
  border: 0;
  background: transparent;
  color: var(--pms-color-text-secondary);
  font-size: var(--pms-font-size-14);
  font-weight: var(--pms-font-weight-medium);
  cursor: pointer;
}
.more-toggle:focus-visible {
  outline: 2px solid var(--pms-color-primary);
  outline-offset: 2px;
}
.more-panel {
  display: flex;
  flex-direction: column;
  gap: var(--pms-spacing-16);
  padding: var(--pms-spacing-4) 0 var(--pms-spacing-8);
}
.submit-bar {
  position: fixed;
  left: 0;
  right: 0;
  bottom: 0;
  z-index: 80;
  padding: 10px var(--pms-spacing-16) calc(10px + env(safe-area-inset-bottom));
  border-top: 1px solid var(--pms-color-border);
  background: var(--pms-color-surface);
  box-shadow: 0 -4px 16px rgba(15, 23, 42, 0.06);
}
.submit-bar__inner {
  width: 100%;
  max-width: 720px;
  margin: 0 auto;
}
.submit-button {
  width: 100%;
  height: 48px;
  font-size: var(--pms-font-size-16);
}

@media (min-width: 768px) and (max-width: 991.98px) {
  .submit-bar { left: var(--pms-sidebar-rail-width); }
}
@media (min-width: 992px) {
  .submit-bar { left: var(--pms-sidebar-width); }
}
@media (max-width: 767.98px) {
  .repair-page { max-width: none; gap: var(--pms-spacing-16); }
  .submit-bar { padding-left: var(--pms-spacing-12); padding-right: var(--pms-spacing-12); }
}
</style>

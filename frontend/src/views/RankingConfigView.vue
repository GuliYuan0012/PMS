<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { getRankingConfig, updateRankingConfig } from '@/api/ranking'
import { RANKING_CONFIG_GROUPS } from '@/config/rankingConfigMeta'
import AppIcon from '@/components/AppIcon.vue'
import PageGuide from '@/components/PageGuide.vue'
import ChangeConfirmDialog from '@/components/ChangeConfirmDialog.vue'

const GROUPS = RANKING_CONFIG_GROUPS
const dims = GROUPS[0].items.filter((item) => item.editable)

const cfg = ref({})
const loading = ref(false)
const saving = ref(false)
const openGroups = ref(GROUPS.map((group) => group.key))
const confirmDialog = ref(false)
const changes = ref([])

const weights = reactive({ rating: 30, sample: 20, completion: 20, speed: 15, reputation: 15 })
const original = reactive({ rating: 30, sample: 20, completion: 20, speed: 15, reputation: 15 })

const total = computed(() => dims.reduce((sum, item) => sum + Number(weights[item.field] || 0), 0))
const valid = computed(() => Math.abs(total.value - 100) < 1e-6)
const changedDims = computed(() => dims.filter((item) => Number(weights[item.field]) !== Number(original[item.field])))

function numberOr(value, fallback) {
  const n = Number(value)
  return Number.isFinite(n) ? n : fallback
}

function formatValue(item) {
  const raw = cfg.value[item.key]
  const value = raw === undefined ? item.defaultValue : raw
  if (item.percent) return `${Math.round(numberOr(value, 0) * 100)}%`
  return String(value)
}

function formatDefault(item) {
  if (item.percent) return `${Math.round(numberOr(item.defaultValue, 0) * 100)}%`
  return String(item.defaultValue)
}

async function load() {
  loading.value = true
  try {
    cfg.value = await getRankingConfig()
    dims.forEach((item) => {
      const raw = cfg.value[item.key]
      const value = raw === undefined
        ? Math.round(numberOr(item.defaultValue, 0) * 100)
        : Math.round(numberOr(raw, numberOr(item.defaultValue, 0)) * 100)
      weights[item.field] = value
      original[item.field] = value
    })
  } finally {
    loading.value = false
  }
}

function save() {
  if (!valid.value) {
    ElMessage.warning(`五维权重合计必须等于 100%，当前为 ${total.value}%`)
    return
  }
  if (!changedDims.value.length) {
    ElMessage.info('未修改任何权重')
    return
  }
  changes.value = changedDims.value.map((item) => ({
    label: item.label,
    from: `${original[item.field]}%`,
    to: `${weights[item.field]}%`
  }))
  confirmDialog.value = true
}

async function confirmSave() {
  if (saving.value) return
  saving.value = true
  try {
    const payload = {}
    dims.forEach((item) => {
      payload[item.field] = Number(weights[item.field]) / 100
    })
    await updateRankingConfig(payload)
    ElMessage.success('已保存，并触发全量重算')
    confirmDialog.value = false
    await load()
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
      <p class="page-subtitle">按业务含义分组；五维权重合计必须为 100%，保存后触发全量重算</p>
    </div>

    <el-alert
      type="info"
      :closable="false"
      show-icon
      title="当前仅五维评分权重支持在线修改；防刷规则与超时设置为当前生效值只读展示。"
    />

    <div v-loading="loading" class="config-body">
      <el-collapse v-model="openGroups" class="config-collapse">
        <el-collapse-item v-for="group in GROUPS" :key="group.key" :name="group.key">
          <template #title>
            <div class="group-title">
              <AppIcon :name="group.icon" :size="16" />
              <span>{{ group.title }}</span>
              <el-tag size="small" type="info" effect="plain">{{ group.items.length }} 项</el-tag>
            </div>
          </template>

          <div
            v-if="group.key === 'weights'"
            class="weight-summary"
            :class="{ 'is-invalid': !valid }"
          >
            <span>五维可调权重合计</span>
            <strong>{{ total }}%</strong>
            <span v-if="!valid">必须等于 100%</span>
          </div>

          <div class="config-items">
            <div
              v-for="item in group.items"
              :key="item.key"
              class="config-item"
              :class="{ 'is-readonly': !item.editable }"
            >
              <div class="config-item__head">
                <div class="config-item__title">
                  <span>{{ item.label }}</span>
                  <code>{{ item.key }}</code>
                </div>
                <el-tag v-if="!item.editable" size="small" type="info" effect="plain">只读</el-tag>
              </div>
              <p class="config-item__desc">{{ item.description }}</p>
              <div class="config-item__value">
                <template v-if="item.editable">
                  <el-slider
                    v-model="weights[item.field]"
                    :min="0"
                    :max="100"
                    :step="5"
                    class="config-slider"
                  />
                  <el-input-number
                    v-model="weights[item.field]"
                    :min="0"
                    :max="100"
                    :step="5"
                    size="small"
                    controls-position="right"
                    class="weight-input"
                  />
                  <span class="value-suffix">%</span>
                </template>
                <template v-else>
                  <span class="current-value">{{ formatValue(item) }}</span>
                </template>
                <span class="default-value">默认：{{ formatDefault(item) }}</span>
              </div>
            </div>
          </div>
        </el-collapse-item>
      </el-collapse>

      <div class="save-bar">
        <div class="total-box" :class="{ 'is-invalid': !valid }">
          五维权重合计 <strong>{{ total }}%</strong>
          <span v-if="!valid">（必须等于 100%）</span>
        </div>
        <el-button type="primary" :disabled="!valid" :loading="saving" @click="save">
          保存并重算
        </el-button>
      </div>
    </div>

    <ChangeConfirmDialog
      v-model="confirmDialog"
      title="确认修改排名权重"
      :changes="changes"
      :loading="saving"
      @confirm="confirmSave"
    />
  </div>
</template>

<style scoped>
.page {
  display: flex;
  flex-direction: column;
  gap: var(--pms-spacing-16);
  width: 100%;
  max-width: 980px;
  margin: 0 auto;
}
.config-body {
  display: flex;
  flex-direction: column;
  gap: var(--pms-spacing-12);
}
.config-collapse {
  border: 1px solid var(--pms-color-border);
  border-radius: var(--pms-radius-lg);
  background: var(--pms-color-surface);
  overflow: hidden;
}
.config-collapse :deep(.el-collapse-item__header) {
  height: 48px;
  line-height: 48px;
  padding: 0 var(--pms-spacing-16);
  font-size: var(--pms-font-size-14);
  font-weight: var(--pms-font-weight-semibold);
}
.config-collapse :deep(.el-collapse-item__wrap) {
  border-bottom-color: var(--pms-color-border);
}
.config-collapse :deep(.el-collapse-item__content) {
  padding: 0 var(--pms-spacing-16) var(--pms-spacing-16);
}
.group-title {
  display: inline-flex;
  align-items: center;
  gap: var(--pms-spacing-8);
  color: var(--pms-color-text);
  font-weight: var(--pms-font-weight-semibold);
}
.weight-summary {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: var(--pms-spacing-8);
  margin-bottom: var(--pms-spacing-12);
  padding: var(--pms-spacing-12);
  border: 1px solid var(--pms-color-primary-border);
  border-radius: var(--pms-radius-md);
  background: var(--pms-color-primary-soft);
  color: var(--pms-color-text-secondary);
  font-size: var(--pms-font-size-14);
}
.weight-summary strong {
  color: var(--pms-color-primary);
  font-size: var(--pms-font-size-20);
}
.weight-summary.is-invalid {
  border-color: var(--pms-color-danger-border);
  background: var(--pms-color-danger-soft);
  color: var(--pms-color-danger);
}
.weight-summary.is-invalid strong { color: var(--pms-color-danger); }
.config-items {
  display: flex;
  flex-direction: column;
  gap: var(--pms-spacing-12);
}
.config-item {
  display: flex;
  flex-direction: column;
  gap: var(--pms-spacing-8);
  padding: var(--pms-spacing-12);
  border: 1px solid var(--pms-color-border);
  border-radius: var(--pms-radius-md);
  background: var(--pms-color-surface);
}
.config-item.is-readonly {
  background: var(--pms-color-surface-muted);
}
.config-item__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--pms-spacing-8);
  flex-wrap: wrap;
}
.config-item__title {
  display: flex;
  align-items: baseline;
  gap: var(--pms-spacing-8);
  flex-wrap: wrap;
  color: var(--pms-color-text);
  font-size: var(--pms-font-size-14);
  font-weight: var(--pms-font-weight-semibold);
}
.config-item__title code {
  color: var(--pms-color-text-muted);
  font-size: var(--pms-font-size-12);
  font-weight: var(--pms-font-weight-regular);
  word-break: break-all;
}
.config-item__desc {
  margin: 0;
  color: var(--pms-color-text-secondary);
  font-size: var(--pms-font-size-12);
  line-height: 1.5;
}
.config-item__value {
  display: flex;
  align-items: center;
  gap: var(--pms-spacing-8);
  flex-wrap: wrap;
}
.config-slider {
  flex: 1;
  min-width: 120px;
}
.weight-input {
  width: 110px;
}
.value-suffix {
  color: var(--pms-color-text-muted);
  font-size: var(--pms-font-size-12);
}
.current-value {
  color: var(--pms-color-text);
  font-size: var(--pms-font-size-14);
  font-weight: var(--pms-font-weight-medium);
  word-break: break-all;
}
.default-value {
  margin-left: auto;
  color: var(--pms-color-text-muted);
  font-size: var(--pms-font-size-12);
  white-space: nowrap;
}
.save-bar {
  position: sticky;
  bottom: 0;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--pms-spacing-12);
  flex-wrap: wrap;
  padding: var(--pms-spacing-12) var(--pms-spacing-16);
  border: 1px solid var(--pms-color-border);
  border-radius: var(--pms-radius-lg);
  background: var(--pms-color-surface);
  box-shadow: var(--pms-shadow-sm);
}
.total-box {
  color: var(--pms-color-text-secondary);
  font-size: var(--pms-font-size-14);
}
.total-box strong {
  margin: 0 2px;
  color: var(--pms-color-primary);
  font-size: var(--pms-font-size-16);
}
.total-box.is-invalid,
.total-box.is-invalid strong {
  color: var(--pms-color-danger);
}

@media (max-width: 767.98px) {
  .page { max-width: none; }
  .default-value { margin-left: 0; }
  .save-bar { position: static; }
}
</style>

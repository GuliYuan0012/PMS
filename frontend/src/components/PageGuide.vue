<script setup>
import { computed, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import AppIcon from '@/components/AppIcon.vue'
import { PAGE_GUIDES } from '@/config/pageGuides'

const route = useRoute()
const guideKey = computed(() => String(route.name || ''))
const text = computed(() => PAGE_GUIDES[guideKey.value] || '')
const storageKey = computed(() => `pms.page-guide.dismissed.${guideKey.value}`)

function readDismissed(key) {
  if (!key) return true
  try {
    return localStorage.getItem(`pms.page-guide.dismissed.${key}`) === '1'
  } catch {
    return false
  }
}

const dismissed = ref(true)
watch(
  guideKey,
  (key) => {
    dismissed.value = readDismissed(key)
  },
  { immediate: true }
)

function dismiss() {
  dismissed.value = true
  try {
    localStorage.setItem(storageKey.value, '1')
  } catch {
    // 忽略存储不可用
  }
}
</script>

<template>
  <div v-if="text && !dismissed" class="page-guide" role="note">
    <span class="page-guide__icon" aria-hidden="true">
      <AppIcon name="bulb" :size="16" />
    </span>
    <p class="page-guide__text">{{ text }}</p>
    <button
      type="button"
      class="page-guide__close"
      aria-label="关闭页面说明"
      title="关闭页面说明"
      @click="dismiss"
    >
      <AppIcon name="x" :size="14" />
    </button>
  </div>
</template>

<style scoped>
.page-guide {
  display: flex;
  align-items: flex-start;
  gap: var(--pms-spacing-8);
  width: 100%;
  padding: var(--pms-spacing-10, 10px) var(--pms-spacing-12);
  border: 1px solid var(--pms-color-primary-border);
  border-radius: var(--pms-radius-md);
  background: var(--pms-color-primary-soft);
  color: var(--pms-color-text-secondary);
}
.page-guide__icon {
  display: inline-flex;
  align-items: center;
  margin-top: 1px;
  flex: 0 0 auto;
  color: var(--pms-color-primary);
}
.page-guide__text {
  margin: 0;
  flex: 1;
  min-width: 0;
  font-size: var(--pms-font-size-13, 13px);
  line-height: 1.5;
  word-break: break-word;
}
.page-guide__close {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 22px;
  height: 22px;
  flex: 0 0 auto;
  padding: 0;
  border: 0;
  border-radius: var(--pms-radius-sm);
  background: transparent;
  color: var(--pms-color-text-muted);
  cursor: pointer;
}
.page-guide__close:hover {
  color: var(--pms-color-text);
  background: var(--pms-color-surface);
}
.page-guide__close:focus-visible {
  outline: 2px solid var(--pms-color-primary);
  outline-offset: 1px;
}
</style>

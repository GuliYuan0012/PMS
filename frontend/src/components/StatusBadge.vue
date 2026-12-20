<script setup>
import { computed } from 'vue'
import { statusInfo } from '@/config/statusMap'
import { useAuthStore } from '@/stores/auth'

/** 状态徽章：按照状态机色板渲染（module + status），颜色全部来自设计令牌 */
const props = defineProps({
  module: { type: String, required: true },
  status: { type: [String, Number], default: '' },
  label: { type: String, default: '' },
  size: { type: String, default: 'md' },
  /** admin=管理端细状态；resident=住户端简化文案；缺省按当前登录角色自动判断 */
  audience: { type: String, default: '' }
})

const auth = useAuthStore()
const scene = computed(() => props.audience || (auth.role === 'RESIDENT' ? 'resident' : 'admin'))
const info = computed(() => statusInfo(props.module, props.status, scene.value))
const text = computed(() => props.label || info.value.label)
// 仅管理端保留原始状态码 tooltip；住户端不展示英文码
const tooltip = computed(() =>
  scene.value === 'admin' && props.status !== '' && props.status !== null && props.status !== undefined
    ? `状态码：${props.status}`
    : ''
)
</script>

<template>
  <span
    class="pms-badge"
    :class="[`pms-badge--${info.tone}`, `pms-badge--${size}`]"
    :data-status="status"
    :title="tooltip || undefined"
  >
    <span class="pms-badge__dot" aria-hidden="true" />
    {{ text }}
  </span>
</template>

<style scoped>
.pms-badge {
  display: inline-flex;
  align-items: center;
  gap: var(--pms-spacing-4);
  padding: 2px 10px;
  border-radius: var(--pms-radius-pill);
  border: 1px solid transparent;
  font-size: var(--pms-font-size-12);
  line-height: 20px;
  font-weight: var(--pms-font-weight-medium);
  white-space: nowrap;
  vertical-align: middle;
}
.pms-badge--sm {
  padding: 0 8px;
  line-height: 18px;
  font-size: var(--pms-font-size-12);
}
.pms-badge__dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: currentColor;
  flex: 0 0 auto;
}
.pms-badge--primary {
  color: var(--pms-color-primary);
  background: var(--pms-color-primary-soft);
  border-color: var(--pms-color-primary-border);
}
.pms-badge--secondary {
  color: var(--pms-color-secondary);
  background: var(--pms-color-secondary-soft);
  border-color: var(--pms-color-secondary-border);
}
.pms-badge--success {
  color: var(--pms-color-success);
  background: var(--pms-color-success-soft);
  border-color: var(--pms-color-success-border);
}
.pms-badge--warning {
  color: var(--pms-color-warning);
  background: var(--pms-color-warning-soft);
  border-color: var(--pms-color-warning-border);
}
.pms-badge--danger {
  color: var(--pms-color-danger);
  background: var(--pms-color-danger-soft);
  border-color: var(--pms-color-danger-border);
}
.pms-badge--info {
  color: var(--pms-color-info);
  background: var(--pms-color-info-soft);
  border-color: var(--pms-color-info-border);
}
.pms-badge--neutral {
  color: var(--pms-color-text-muted);
  background: var(--pms-color-info-soft);
  border-color: var(--pms-color-info-border);
}
</style>

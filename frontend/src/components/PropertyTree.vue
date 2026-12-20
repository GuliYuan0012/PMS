<script setup>
import { computed, ref } from 'vue'
import AppIcon from '@/components/AppIcon.vue'

/**
 * 房产层级树（小区 → 楼栋 → 单元）：图标 + 数量角标 + 搜索 + 节点操作。
 * nodes: [{ key, type, label, badge, raw, children }]
 */
const props = defineProps({
  nodes: { type: Array, default: () => [] },
  selectedKey: { type: String, default: '' },
  loading: { type: Boolean, default: false }
})
const emit = defineEmits([
  'select', 'create-building', 'edit-building', 'delete-building', 'create-unit', 'delete-unit'
])

const keyword = ref('')

const filtered = computed(() => {
  const kw = keyword.value.trim().toLowerCase()
  if (!kw) return props.nodes
  const walk = (node) => {
    const children = (node.children || []).map(walk).filter(Boolean)
    const selfMatch = String(node.label || '').toLowerCase().includes(kw)
    if (selfMatch) return { ...node, children: node.children || [] }
    if (children.length) return { ...node, children }
    return null
  }
  return props.nodes.map(walk).filter(Boolean)
})

const renderKey = computed(() => keyword.value)
const hasBuildings = computed(() => props.nodes.some((n) => (n.children || []).length > 0))

function iconOf(node) {
  if (node.type === 'project') return 'building'
  if (node.type === 'building') return 'home'
  return 'layers'
}
function labelOf(node) {
  return node.type === 'building' ? `${node.label} 栋` : node.label
}

function onNodeClick(data) {
  emit('select', data)
}
function doAction(event, name, node) {
  event.stopPropagation()
  emit(name, node)
}
</script>

<template>
  <div class="property-tree">
    <div class="pt-search">
      <el-input v-model="keyword" placeholder="搜索小区 / 楼栋 / 单元" clearable size="default" />
    </div>

    <div v-loading="loading" class="pt-body">
      <el-empty
        v-if="!hasBuildings"
        :description="keyword ? '没有匹配的楼栋 / 单元' : '该小区暂无楼栋，请先新增楼栋'"
        :image-size="60"
      >
        <p class="pt-empty-hint">先建楼栋，再建单元和房间</p>
        <el-button v-if="!keyword" type="primary" plain size="small" @click="emit('create-building')">
          新增楼栋
        </el-button>
      </el-empty>
      <el-empty
        v-else-if="!filtered.length"
        description="没有匹配的楼栋 / 单元"
        :image-size="60"
      />

      <el-tree
        v-else
        :key="renderKey"
        :data="filtered"
        node-key="key"
        :props="{ label: 'label', children: 'children' }"
        default-expand-all
        :expand-on-click-node="false"
        @node-click="onNodeClick"
      >
        <template #default="{ data }">
          <div class="tree-node" :class="{ 'is-selected': data.key === selectedKey }">
            <AppIcon :name="iconOf(data)" :size="16" class="node-icon" />
            <span class="node-label">{{ labelOf(data) }}</span>
            <span v-if="data.badge" class="node-badge">{{ data.badge }}</span>
            <span class="node-actions">
              <template v-if="data.type === 'project'">
                <el-tooltip content="新增楼栋" placement="top" :show-after="200">
                  <button type="button" class="node-action" aria-label="新增楼栋" @click="doAction($event, 'create-building', data)">
                    <AppIcon name="plus" :size="14" />
                  </button>
                </el-tooltip>
              </template>
              <template v-else-if="data.type === 'building'">
                <el-tooltip content="编辑楼栋" placement="top" :show-after="200">
                  <button type="button" class="node-action" aria-label="编辑楼栋" @click="doAction($event, 'edit-building', data)">
                    <AppIcon name="edit" :size="14" />
                  </button>
                </el-tooltip>
                <el-tooltip content="新增单元" placement="top" :show-after="200">
                  <button type="button" class="node-action" aria-label="新增单元" @click="doAction($event, 'create-unit', data)">
                    <AppIcon name="plus" :size="14" />
                  </button>
                </el-tooltip>
                <el-tooltip content="删除楼栋" placement="top" :show-after="200">
                  <button type="button" class="node-action danger" aria-label="删除楼栋" @click="doAction($event, 'delete-building', data)">
                    <AppIcon name="trash" :size="14" />
                  </button>
                </el-tooltip>
              </template>
              <template v-else-if="data.type === 'unit'">
                <el-tooltip content="删除单元" placement="top" :show-after="200">
                  <button type="button" class="node-action danger" aria-label="删除单元" @click="doAction($event, 'delete-unit', data)">
                    <AppIcon name="trash" :size="14" />
                  </button>
                </el-tooltip>
              </template>
            </span>
          </div>
        </template>
      </el-tree>
    </div>
  </div>
</template>

<style scoped>
.property-tree {
  display: flex;
  flex-direction: column;
  gap: var(--pms-spacing-8);
  min-width: 0;
}
.pt-search :deep(.el-input__wrapper) {
  border-radius: var(--pms-radius-md);
}
.pt-body {
  min-height: 120px;
}
.pt-empty-hint {
  margin: 0 0 var(--pms-spacing-8);
  color: var(--pms-color-text-muted);
  font-size: var(--pms-font-size-12);
}
.tree-node {
  display: flex;
  align-items: center;
  gap: var(--pms-spacing-8);
  width: 100%;
  min-width: 0;
  padding: 1px var(--pms-spacing-4);
  border-radius: var(--pms-radius-sm);
  transition: background-color var(--pms-transition-fast);
}
.tree-node:hover {
  background: var(--pms-color-surface-hover);
}
.tree-node.is-selected {
  background: var(--pms-color-primary-soft);
  color: var(--pms-color-primary);
}
.node-icon {
  color: var(--pms-color-text-muted);
  flex: 0 0 auto;
}
.tree-node.is-selected .node-icon {
  color: var(--pms-color-primary);
}
.node-label {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: var(--pms-font-size-14);
}
.node-badge {
  flex: 0 0 auto;
  padding: 0 6px;
  border-radius: var(--pms-radius-pill);
  background: var(--pms-color-info-soft);
  color: var(--pms-color-text-muted);
  font-size: var(--pms-font-size-12);
  line-height: 18px;
}
.tree-node.is-selected .node-badge {
  background: var(--pms-color-surface);
  color: var(--pms-color-primary);
}
.node-actions {
  display: inline-flex;
  align-items: center;
  gap: 2px;
  flex: 0 0 auto;
  opacity: 0;
  transition: opacity var(--pms-transition-fast);
}
.tree-node:hover .node-actions,
.tree-node:focus-within .node-actions,
.tree-node.is-selected .node-actions {
  opacity: 1;
}
.node-action {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 22px;
  height: 22px;
  padding: 0;
  border: 0;
  border-radius: var(--pms-radius-sm);
  background: transparent;
  color: var(--pms-color-text-muted);
  cursor: pointer;
}
.node-action:hover {
  background: var(--pms-color-primary-soft);
  color: var(--pms-color-primary);
}
.node-action.danger:hover {
  background: var(--pms-color-danger-soft);
  color: var(--pms-color-danger);
}
:deep(.el-tree-node__content) {
  height: 36px;
  border-radius: var(--pms-radius-sm);
}
:deep(.el-tree) {
  background: transparent;
}
@media (max-width: 767.98px) {
  .node-actions {
    opacity: 1;
  }
}
</style>

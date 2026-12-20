<script setup>
import { ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import AppIcon from '@/components/AppIcon.vue'

/**
 * 图片上传：支持拍照（capture="environment"）+ 相册多选 + 缩略图预览（点击大图）+ 删除。
 * v-model 为 File 数组；组件内部管理 objectURL。
 */
const props = defineProps({
  modelValue: { type: Array, default: () => [] },
  max: { type: Number, default: 6 },
  maxSizeMb: { type: Number, default: 2 },
  accept: { type: String, default: 'image/*' },
  disabled: { type: Boolean, default: false }
})
const emit = defineEmits(['update:modelValue'])

const galleryInput = ref(null)
const cameraInput = ref(null)
const items = ref([])
let seq = 0

const previewIndex = ref(null)

function currentFiles() {
  return items.value.map((i) => i.file)
}

function readAsDataUrl(file) {
  return new Promise((resolve, reject) => {
    const reader = new FileReader()
    reader.onload = () => resolve(String(reader.result || ''))
    reader.onerror = () => reject(new Error('读取图片失败'))
    reader.readAsDataURL(file)
  })
}

async function addFiles(fileList) {
  if (props.disabled) return
  const files = Array.from(fileList || []).filter(Boolean)
  if (!files.length) return
  const remain = props.max - items.value.length
  if (remain <= 0) {
    ElMessage.warning(`最多上传 ${props.max} 张图片`)
    return
  }
  const accepted = []
  for (const file of files) {
    if (accepted.length >= remain) {
      ElMessage.warning(`最多上传 ${props.max} 张图片，已忽略多余图片`)
      break
    }
    if (!String(file.type || '').startsWith('image/')) {
      ElMessage.warning(`「${file.name}」不是图片文件`)
      continue
    }
    if (file.size > props.maxSizeMb * 1024 * 1024) {
      ElMessage.warning(`「${file.name}」超过 ${props.maxSizeMb}MB，请压缩后重试`)
      continue
    }
    accepted.push(file)
  }
  if (!accepted.length) return
  // 使用 dataURL 生成预览，避免 objectURL 生命周期问题，移动端与桌面端一致
  const next = []
  for (const file of accepted) {
    try {
      next.push({ key: ++seq, file, url: await readAsDataUrl(file) })
    } catch {
      ElMessage.warning(`「${file.name}」预览生成失败`)
    }
  }
  if (!next.length) return
  items.value = [...items.value, ...next]
  emit('update:modelValue', currentFiles())
}

function onGalleryChange(event) {
  addFiles(event.target.files)
  event.target.value = ''
}
function onCameraChange(event) {
  addFiles(event.target.files)
  event.target.value = ''
}
function removeAt(index) {
  items.value.splice(index, 1)
  if (previewIndex.value !== null) {
    if (!items.value.length) previewIndex.value = null
    else if (previewIndex.value >= items.value.length) previewIndex.value = items.value.length - 1
  }
  emit('update:modelValue', currentFiles())
}
function openPreview(index) { previewIndex.value = index }
function closePreview() { previewIndex.value = null }
function stepPreview(delta) {
  if (previewIndex.value === null) return
  previewIndex.value = (previewIndex.value + delta + items.value.length) % items.value.length
}
function clear() {
  previewIndex.value = null
  items.value = []
  emit('update:modelValue', [])
}

// 父级清空（表单重置/提交成功）时同步清理预览
watch(() => props.modelValue, (val) => {
  if ((!val || val.length === 0) && items.value.length) {
    previewIndex.value = null
    items.value = []
  }
})

defineExpose({ clear })
</script>

<template>
  <div class="img-uploader" :class="{ 'is-disabled': disabled }">
    <div class="img-grid">
      <div v-for="(item, index) in items" :key="item.key" class="img-item">
        <img
          :src="item.url"
          :alt="item.file.name"
          class="img-thumb"
          @click="openPreview(index)"
        />
        <button
          v-if="!disabled"
          type="button"
          class="img-remove"
          aria-label="移除图片"
          @click="removeAt(index)"
        >
          ×
        </button>
      </div>
      <button
        v-if="!disabled && items.length < max"
        type="button"
        class="img-add"
        @click="galleryInput?.click()"
      >
        <AppIcon name="plus" :size="20" />
        <span>选择图片</span>
      </button>
    </div>

    <div class="img-actions">
      <el-button v-if="!disabled && items.length < max" size="small" @click="cameraInput?.click()">
        <AppIcon name="camera" :size="16" />
        <span class="img-camera-text">拍照</span>
      </el-button>
      <span class="img-hint">
        最多 {{ max }} 张，单张 ≤ {{ maxSizeMb }}MB；支持拍照与多选，点击图片可预览
      </span>
    </div>

    <input
      ref="galleryInput"
      class="img-native"
      type="file"
      :accept="accept"
      multiple
      :disabled="disabled"
      aria-label="选择图片（可多选）"
      @change="onGalleryChange"
    />
    <!-- 手机端点击后直接调用相机（capture=environment） -->
    <input
      ref="cameraInput"
      class="img-native"
      type="file"
      :accept="accept"
      capture="environment"
      :disabled="disabled"
      aria-label="拍照上传"
      @change="onCameraChange"
    />

    <Teleport to="body">
      <div v-if="previewIndex !== null && items[previewIndex]" class="img-viewer" role="dialog" aria-label="图片预览" @click="closePreview">
        <button type="button" class="img-viewer-close" aria-label="关闭预览" @click.stop="closePreview">×</button>
        <button v-if="items.length > 1" type="button" class="img-viewer-nav prev" aria-label="上一张" @click.stop="stepPreview(-1)">‹</button>
        <img :src="items[previewIndex].url" :alt="items[previewIndex].file.name" class="img-viewer-img" @click.stop />
        <button v-if="items.length > 1" type="button" class="img-viewer-nav next" aria-label="下一张" @click.stop="stepPreview(1)">›</button>
        <span class="img-viewer-count">{{ previewIndex + 1 }} / {{ items.length }}</span>
      </div>
    </Teleport>
  </div>
</template>

<style scoped>
.img-uploader {
  width: 100%;
  min-width: 0;
}
.img-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(88px, 1fr));
  gap: var(--pms-spacing-8);
}
.img-item {
  position: relative;
  aspect-ratio: 1 / 1;
  border-radius: var(--pms-radius-md);
  overflow: hidden;
  border: 1px solid var(--pms-color-border);
  background: var(--pms-color-surface-muted);
}
.img-thumb {
  width: 100%;
  height: 100%;
  display: block;
  object-fit: cover;
  cursor: zoom-in;
}
.img-viewer {
  position: fixed;
  inset: 0;
  z-index: 4000;
  background: rgba(0, 0, 0, 0.86);
  display: flex;
  align-items: center;
  justify-content: center;
  padding: var(--pms-spacing-24);
}
.img-viewer-img {
  max-width: 100%;
  max-height: 100%;
  object-fit: contain;
  border-radius: var(--pms-radius-sm);
  box-shadow: var(--pms-shadow-lg);
}
.img-viewer-close {
  position: absolute;
  top: 14px;
  right: 16px;
  width: 36px;
  height: 36px;
  border: 0;
  border-radius: 50%;
  background: rgba(255, 255, 255, 0.18);
  color: #fff;
  font-size: 24px;
  line-height: 34px;
  cursor: pointer;
}
.img-viewer-nav {
  position: absolute;
  top: 50%;
  transform: translateY(-50%);
  width: 40px;
  height: 52px;
  border: 0;
  border-radius: var(--pms-radius-md);
  background: rgba(255, 255, 255, 0.16);
  color: #fff;
  font-size: 30px;
  line-height: 48px;
  cursor: pointer;
}
.img-viewer-nav.prev { left: 12px; }
.img-viewer-nav.next { right: 12px; }
.img-viewer-count {
  position: absolute;
  bottom: 18px;
  left: 50%;
  transform: translateX(-50%);
  color: #fff;
  font-size: var(--pms-font-size-12);
  background: rgba(0, 0, 0, 0.4);
  padding: 2px 10px;
  border-radius: var(--pms-radius-pill);
}
.img-remove {
  position: absolute;
  top: 4px;
  right: 4px;
  width: 22px;
  height: 22px;
  border: 0;
  border-radius: 50%;
  background: rgba(15, 23, 42, 0.62);
  color: #fff;
  font-size: 15px;
  line-height: 20px;
  cursor: pointer;
  display: inline-flex;
  align-items: center;
  justify-content: center;
}
.img-add {
  aspect-ratio: 1 / 1;
  border: 1px dashed var(--pms-color-border-strong);
  border-radius: var(--pms-radius-md);
  background: var(--pms-color-surface-muted);
  color: var(--pms-color-text-muted);
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: var(--pms-spacing-4);
  font-size: var(--pms-font-size-12);
  cursor: pointer;
  transition: border-color var(--pms-transition-fast), color var(--pms-transition-fast);
}
.img-add:hover {
  border-color: var(--pms-color-primary);
  color: var(--pms-color-primary);
}
.img-actions {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: var(--pms-spacing-8);
  margin-top: var(--pms-spacing-8);
}
.img-camera-text {
  margin-left: var(--pms-spacing-4);
}
.img-hint {
  color: var(--pms-color-text-muted);
  font-size: var(--pms-font-size-12);
  line-height: 1.5;
}
.img-native {
  position: absolute;
  width: 1px;
  height: 1px;
  opacity: 0;
  overflow: hidden;
  clip: rect(0 0 0 0);
  pointer-events: none;
}
</style>

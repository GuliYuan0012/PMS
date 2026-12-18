<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import request from '@/api/request'
import {
  getPropertyTree, createBuilding, updateBuilding, deleteBuilding,
  createUnit, deleteUnit, listRooms, createRoom, updateRoom, deleteRoom,
  importRooms, downloadRoomTemplate
} from '@/api/property'
import { label } from '@/utils/labels'

const ROOM_TYPE = { RESIDENTIAL: '住宅', SHOP: '商铺', PARKING: '车位' }
const ROOM_STATUS = { VACANT: '空置', OCCUPIED: '已入住', SOLD_UNOCCUPIED: '已售未入住', NORMAL: '已入住' }

const loading = ref(false)
const projects = ref([])
const projectId = ref(null)
const tree = ref([])
const selected = ref({ type: '', raw: null })   // 选中的树节点
const expandedKeys = ref([])

const treeData = computed(() => buildTree(tree.value))

function buildTree(nodes) {
  const out = []
  for (const p of nodes) {
    const pNode = {
      key: `p-${p.projectId}`, type: 'project', label: p.projectName, raw: p, children: []
    }
    for (const b of p.buildings) {
      const bNode = {
        key: `b-${b.buildingId}`, type: 'building', label: b.name, raw: b, children: []
      }
      for (const u of b.units) {
        bNode.children.push({
          key: `u-${u.unitId}`, type: 'unit', label: u.name, raw: u, children: []
        })
      }
      pNode.children.push(bNode)
    }
    out.push(pNode)
  }
  return out
}

// ---------------- 选中单元后的房间表 ----------------
const rooms = ref([])
const roomTotal = ref(0)
const roomPage = ref(1)
const roomPageSize = ref(10)
const roomsLoading = ref(false)

const selectedUnit = computed(() => (selected.value.type === 'unit' ? selected.value.raw : null))

function onNodeClick(node) {
  selected.value = { type: node.type, raw: node.raw }
  if (node.type === 'unit') {
    roomPage.value = 1
    loadRooms()
  }
}

async function loadRooms() {
  if (!selectedUnit.value) return
  roomsLoading.value = true
  try {
    const data = await listRooms(selectedUnit.value.unitId, roomPage.value, roomPageSize.value)
    rooms.value = data.list || []
    roomTotal.value = data.total || 0
  } finally {
    roomsLoading.value = false
  }
}

// ---------------- 数据加载 ----------------
async function loadProjects() {
  const data = await request.get('/admin/projects', { params: { page: 1, pageSize: 50 } })
  projects.value = data.list || []
  if (!projectId.value && projects.value.length) projectId.value = projects.value[0].id
  if (projectId.value && !projects.value.some((p) => p.id === projectId.value)) {
    projectId.value = projects.value.length ? projects.value[0].id : null
  }
}

async function loadTree() {
  loading.value = true
  try {
    tree.value = await getPropertyTree(projectId.value)
    // 默认展开所有节点
    expandedKeys.value = treeData.value.flatMap((p) => [
      p.key,
      ...(p.children || []).map((b) => b.key)
    ])
    if (selected.value.type === 'unit') {
      // 刷新后如果选中的单元已不存在，清空选择
      const exists = treeData.value.some((p) => (p.children || []).some((b) => (b.children || []).some((u) => u.raw.unitId === selected.value.raw.unitId)))
      if (!exists) selected.value = { type: '', raw: null }
      else loadRooms()
    }
  } finally {
    loading.value = false
  }
}

async function onProjectChange() {
  selected.value = { type: '', raw: null }
  rooms.value = []
  await loadTree()
}

// ---------------- 楼栋 ----------------
const buildingDialog = ref(false)
const editingBuildingId = ref(null)
const buildingForm = reactive({ name: '', floorCount: 6, unitCount: 1 })

function openCreateBuilding() {
  if (!projectId.value) {
    ElMessage.warning('请先选择小区')
    return
  }
  editingBuildingId.value = null
  Object.assign(buildingForm, { name: '', floorCount: 6, unitCount: 1 })
  buildingDialog.value = true
}

function openEditBuilding(b) {
  editingBuildingId.value = b.buildingId
  Object.assign(buildingForm, { name: b.name, floorCount: b.floorCount, unitCount: b.unitCount })
  buildingDialog.value = true
}

async function saveBuilding() {
  if (!buildingForm.name) {
    ElMessage.warning('请填写楼栋名称')
    return
  }
  const payload = {
    name: buildingForm.name,
    floorCount: Number(buildingForm.floorCount || 0),
    unitCount: Number(buildingForm.unitCount || 0)
  }
  if (editingBuildingId.value) {
    await updateBuilding(editingBuildingId.value, payload)
    ElMessage.success('楼栋已更新')
  } else {
    await createBuilding({ ...payload, projectId: projectId.value })
    ElMessage.success('楼栋已新增')
  }
  buildingDialog.value = false
  await loadTree()
}

async function removeBuilding(b) {
  try {
    await ElMessageBox.confirm(`确认删除楼栋「${b.name}」？删除前会校验楼栋下是否仍有房间`, '删除确认', { type: 'warning' })
  } catch {
    return
  }
  try {
    await deleteBuilding(b.buildingId)
    ElMessage.success('已删除')
    await loadTree()
  } catch (e) {
    handleBizError(e)
  }
}

// ---------------- 单元 ----------------
const unitDialog = ref(false)
const unitBuildingId = ref(null)
const unitName = ref('')

function openCreateUnit(buildingNode) {
  unitBuildingId.value = buildingNode.buildingId
  unitName.value = ''
  unitDialog.value = true
}

async function saveUnit() {
  if (!unitName.value.trim()) {
    ElMessage.warning('请填写单元名称')
    return
  }
  await createUnit(unitBuildingId.value, unitName.value.trim())
  ElMessage.success('单元已新增')
  unitDialog.value = false
  await loadTree()
}

async function removeUnit(unit) {
  try {
    await ElMessageBox.confirm(`确认删除单元「${unit.name}」？删除前会校验单元下是否仍有房间`, '删除确认', { type: 'warning' })
  } catch {
    return
  }
  try {
    await deleteUnit(unit.unitId)
    ElMessage.success('已删除')
    if (selected.value.type === 'unit' && selected.value.raw.unitId === unit.unitId) {
      selected.value = { type: '', raw: null }
      rooms.value = []
    }
    await loadTree()
  } catch (e) {
    handleBizError(e)
  }
}

// ---------------- 房间 ----------------
const roomDialog = ref(false)
const editingRoomId = ref(null)
const roomForm = reactive({ roomNo: '', area: null, layout: '', roomType: 'RESIDENTIAL', status: 'VACANT' })

function openCreateRoom() {
  if (!selectedUnit.value) {
    ElMessage.warning('请先在左侧选择单元')
    return
  }
  editingRoomId.value = null
  Object.assign(roomForm, { roomNo: '', area: null, layout: '', roomType: 'RESIDENTIAL', status: 'VACANT' })
  roomDialog.value = true
}

function openEditRoom(row) {
  editingRoomId.value = row.roomId
  Object.assign(roomForm, {
    roomNo: row.roomNo, area: row.area, layout: row.layout || '',
    roomType: row.roomType, status: row.status === 'NORMAL' ? 'OCCUPIED' : row.status
  })
  roomDialog.value = true
}

async function saveRoom() {
  if (!roomForm.roomNo) {
    ElMessage.warning('请填写房间号')
    return
  }
  if (!roomForm.area || Number(roomForm.area) <= 0) {
    ElMessage.warning('建筑面积必须大于 0')
    return
  }
  const payload = { ...roomForm, area: Number(roomForm.area) }
  if (editingRoomId.value) {
    await updateRoom(editingRoomId.value, payload)
    ElMessage.success('房间已更新')
  } else {
    await createRoom({ ...payload, unitId: selectedUnit.value.unitId })
    ElMessage.success('房间已新增')
  }
  roomDialog.value = false
  await loadRooms()
  await loadTree()
}

async function removeRoom(row) {
  try {
    await ElMessageBox.confirm(
      `确认删除房间「${row.roomNo}」？\n若已绑定业主或存在未结清账单，将无法删除。`,
      '删除确认', { type: 'warning' }
    )
  } catch {
    return
  }
  try {
    await deleteRoom(row.roomId)
    ElMessage.success('已删除')
    if (rooms.value.length === 1 && roomPage.value > 1) roomPage.value -= 1
    await loadRooms()
    await loadTree()
  } catch (e) {
    handleBizError(e)
  }
}

/** 把 42201 等业务码转成更友好的说明 */
function handleBizError(e) {
  const body = e?.response?.data
  if (!body) return
  if (body.code === 42201) {
    ElMessageBox.alert(
      (body.message || '当前操作被业务规则拒绝') + '。若需继续，请先解绑相关住户并结清对应账单。',
      '无法完成操作',
      { type: 'warning', confirmButtonText: '知道了' }
    )
  }
}

// ---------------- Excel 导入 ----------------
const importDialog = ref(false)
const importFile = ref(null)
const importing = ref(false)
const importResult = ref(null)

function openImport() {
  if (!selectedUnit.value) {
    ElMessage.warning('请先在左侧选择单元')
    return
  }
  importFile.value = null
  importResult.value = null
  importDialog.value = true
}

function onFileChange(file) {
  importFile.value = file.raw
}

function onFileRemove() {
  importFile.value = null
}

async function doImport() {
  if (!importFile.value) {
    ElMessage.warning('请选择 Excel 文件')
    return
  }
  importing.value = true
  try {
    importResult.value = await importRooms(selectedUnit.value.unitId, importFile.value)
    ElMessage.success(`导入完成：成功 ${importResult.value.success} 条，失败 ${importResult.value.failed.length} 条`)
    await loadRooms()
  } finally {
    importing.value = false
  }
}

async function onDownloadTemplate() {
  try {
    await downloadRoomTemplate()
  } catch {
    ElMessage.error('模板下载失败，请确认已登录')
  }
}

onMounted(async () => {
  await loadProjects()
  await loadTree()
})
</script>

<template>
  <div class="page">
    <div class="page-head">
      <h2 class="page-title">房产结构</h2>
      <p class="page-subtitle">小区 → 楼栋 → 单元 → 房间 的层级维护</p>
    </div>

    <div class="toolbar">
      <el-select v-model="projectId" placeholder="选择小区" style="width: 220px" @change="onProjectChange">
        <el-option v-for="p in projects" :key="p.id" :label="p.name" :value="p.id" />
      </el-select>
      <el-button type="primary" @click="openCreateBuilding">新增楼栋</el-button>
      <el-button @click="loadTree">刷新</el-button>
      <el-button link type="primary" @click="onDownloadTemplate">下载导入模板</el-button>
    </div>

    <div class="layout">
      <!-- 左侧树 -->
      <el-card class="tree-card" shadow="never" v-loading="loading">
        <template #header>房产层级</template>
        <el-empty v-if="!treeData.length" description="该小区暂无楼栋，请先新增楼栋" :image-size="60" />
        <el-tree
          v-else
          :data="treeData"
          node-key="key"
          default-expand-all
          highlight-current
          :expand-on-click-node="false"
          @node-click="onNodeClick"
        >
          <template #default="{ data }">
            <div class="tree-node">
              <span class="node-label">{{ data.type === 'unit' ? data.label : data.type === 'building' ? `${data.label} 栋` : data.label }}</span>
              <span class="node-actions">
                <template v-if="data.type === 'building'">
                  <el-button size="small" link type="primary" @click.stop="openEditBuilding(data.raw)">编辑</el-button>
                  <el-button size="small" link type="primary" @click.stop="openCreateUnit(data.raw)">+单元</el-button>
                  <el-button size="small" link type="danger" @click.stop="removeBuilding(data.raw)">删除</el-button>
                </template>
                <template v-else-if="data.type === 'unit'">
                  <el-button size="small" link type="danger" @click.stop="removeUnit(data.raw)">删除</el-button>
                </template>
                <template v-else>
                  <el-button size="small" link type="primary" @click.stop="openCreateBuilding">+楼栋</el-button>
                </template>
              </span>
            </div>
          </template>
        </el-tree>
      </el-card>

      <!-- 右侧房间表 -->
      <el-card class="rooms-card" shadow="never">
        <template #header>
          <div class="rooms-head">
            <span v-if="selectedUnit">{{ selectedUnit.name }} 的房间</span>
            <span v-else class="muted">请在左侧选择一个单元</span>
            <span class="grow" />
            <el-button type="primary" size="small" :disabled="!selectedUnit" @click="openCreateRoom">新增房间</el-button>
            <el-button size="small" :disabled="!selectedUnit" @click="openImport">Excel 导入</el-button>
          </div>
        </template>

        <el-empty v-if="!selectedUnit" description="选择单元后显示房间列表" :image-size="70" />
        <template v-else>
          <el-table v-loading="roomsLoading" :data="rooms" stripe empty-text="该单元暂无房间">
            <el-table-column prop="roomNo" label="房间号" width="120" />
            <el-table-column label="建筑面积(㎡)" width="130">
              <template #default="{ row }">{{ row.area }}</template>
            </el-table-column>
            <el-table-column label="户型" min-width="120">
              <template #default="{ row }">{{ row.layout || '—' }}</template>
            </el-table-column>
            <el-table-column label="房屋类型" width="110">
              <template #default="{ row }">{{ label(ROOM_TYPE, row.roomType) }}</template>
            </el-table-column>
            <el-table-column label="状态" width="120">
              <template #default="{ row }">
                <el-tag :type="row.status === 'VACANT' ? 'info' : row.status === 'SOLD_UNOCCUPIED' ? 'warning' : 'success'" size="small">
                  {{ label(ROOM_STATUS, row.status) }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="140">
              <template #default="{ row }">
                <el-button type="primary" link @click="openEditRoom(row)">编辑</el-button>
                <el-button type="danger" link @click="removeRoom(row)">删除</el-button>
              </template>
            </el-table-column>
          </el-table>

          <el-pagination
            v-if="roomTotal > roomPageSize"
            v-model:current-page="roomPage"
            :page-size="roomPageSize"
            :total="roomTotal"
            layout="total, prev, pager, next"
            style="margin-top: 14px"
            @current-change="loadRooms"
          />
        </template>
      </el-card>
    </div>

    <!-- 楼栋弹窗 -->
    <el-dialog v-model="buildingDialog" :title="editingBuildingId ? '编辑楼栋' : '新增楼栋'" width="460px">
      <el-form label-width="90px">
        <el-form-item label="楼栋名称" required>
          <el-input v-model="buildingForm.name" maxlength="50" placeholder="如 3 号楼" />
        </el-form-item>
        <el-form-item label="楼层数">
          <el-input v-model="buildingForm.floorCount" placeholder="如 6" />
        </el-form-item>
        <el-form-item label="单元数">
          <el-input v-model="buildingForm.unitCount" placeholder="新增时自动生成 N 个单元" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="buildingDialog = false">取消</el-button>
        <el-button type="primary" @click="saveBuilding">保存</el-button>
      </template>
    </el-dialog>

    <!-- 单元弹窗 -->
    <el-dialog v-model="unitDialog" title="新增单元" width="420px">
      <el-form label-width="90px">
        <el-form-item label="单元名称" required>
          <el-input v-model="unitName" maxlength="50" placeholder="如 2 单元" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="unitDialog = false">取消</el-button>
        <el-button type="primary" @click="saveUnit">保存</el-button>
      </template>
    </el-dialog>

    <!-- 房间弹窗 -->
    <el-dialog v-model="roomDialog" :title="editingRoomId ? '编辑房间' : '新增房间'" width="480px">
      <el-form label-width="96px">
        <el-form-item label="房间号" required>
          <el-input v-model="roomForm.roomNo" maxlength="20" placeholder="同一单元下唯一" />
        </el-form-item>
        <el-form-item label="建筑面积" required>
          <el-input v-model="roomForm.area" placeholder="单位：㎡，必须大于 0" />
        </el-form-item>
        <el-form-item label="户型">
          <el-input v-model="roomForm.layout" maxlength="50" placeholder="如 三室两厅" />
        </el-form-item>
        <el-form-item label="房屋类型">
          <el-select v-model="roomForm.roomType" style="width: 100%">
            <el-option label="住宅" value="RESIDENTIAL" />
            <el-option label="商铺" value="SHOP" />
            <el-option label="车位" value="PARKING" />
          </el-select>
        </el-form-item>
        <el-form-item label="状态">
          <el-select v-model="roomForm.status" style="width: 100%">
            <el-option label="空置" value="VACANT" />
            <el-option label="已入住" value="OCCUPIED" />
            <el-option label="已售未入住" value="SOLD_UNOCCUPIED" />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="roomDialog = false">取消</el-button>
        <el-button type="primary" @click="saveRoom">保存</el-button>
      </template>
    </el-dialog>

    <!-- 导入弹窗 -->
    <el-dialog v-model="importDialog" title="Excel 批量导入房间" width="520px">
      <p class="hint">
        模板列：房间号 / 建筑面积 / 户型 / 房屋类型（住宅、商铺、车位）/ 状态（空置、已入住、已售未入住）。
        同一单元下房间号重复的行会失败，其余行正常导入。
        <el-button link type="primary" @click="onDownloadTemplate">下载模板</el-button>
      </p>
      <el-upload
        drag
        :auto-upload="false"
        :limit="1"
        accept=".xlsx,.xls"
        :on-change="onFileChange"
        :on-remove="onFileRemove"
      >
        <div class="el-upload__text">把 Excel 拖到这里，或 <em>点击选择文件</em></div>
      </el-upload>

      <template v-if="importResult">
        <el-alert
          :closable="false"
          :type="importResult.failed.length ? 'warning' : 'success'"
          show-icon
          style="margin-top: 14px"
          :title="`共 ${importResult.total} 行：成功 ${importResult.success} 条，失败 ${importResult.failed.length} 条`"
        />
        <el-table v-if="importResult.failed.length" :data="importResult.failed" size="small" style="margin-top: 10px">
          <el-table-column prop="row" label="行号" width="80" />
          <el-table-column prop="reason" label="失败原因" />
        </el-table>
      </template>

      <template #footer>
        <el-button @click="importDialog = false">关闭</el-button>
        <el-button type="primary" :loading="importing" @click="doImport">开始导入</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.page { display: flex; flex-direction: column; gap: 16px; }
.toolbar { display: flex; gap: 10px; align-items: center; flex-wrap: wrap; }
.layout { display: flex; gap: 16px; align-items: flex-start; }
.tree-card { width: 320px; flex: 0 0 320px; }
.rooms-card { flex: 1; min-width: 0; }
.tree-node { display: flex; align-items: center; width: 100%; }
.node-label { flex: 1; }
.node-actions { display: none; gap: 2px; }
.tree-node:hover .node-actions { display: inline-flex; }
.rooms-head { display: flex; align-items: center; gap: 10px; }
.grow { flex: 1; }
.muted { color: var(--pms-muted); }
.hint { color: var(--pms-muted); font-size: 12px; line-height: 1.7; margin: 0 0 12px; }
@media (max-width: 900px) {
  .layout { flex-direction: column; }
  .tree-card { width: 100%; flex: 1 1 auto; }
}
</style>

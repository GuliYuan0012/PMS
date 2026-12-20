<script setup>
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import request from '@/api/request'
import { friendlyError } from '@/utils/error'
import { DANGER_CONFIRM } from '@/config/confirmMessages'
import {
  getPropertyTree, createBuilding, updateBuilding, deleteBuilding,
  createUnit, deleteUnit, listRooms, createRoom, updateRoom, deleteRoom,
  importRooms, downloadRoomTemplate
} from '@/api/property'
import { label } from '@/utils/labels'
import { useBreakpoint } from '@/composables/useBreakpoint'
import AppIcon from '@/components/AppIcon.vue'
import PropertyTree from '@/components/PropertyTree.vue'
import ResponsiveTable from '@/components/ResponsiveTable.vue'
import ResponsiveSheet from '@/components/ResponsiveSheet.vue'
import AdminHouseOverviewView from '@/views/AdminHouseOverviewView.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import { statusOptions } from '@/config/statusMap'

const ROOM_TYPE = { RESIDENTIAL: '住宅', SHOP: '商铺', PARKING: '车位' }
const ROLE_TEXT = { OWNER: '业主', FAMILY: '家庭成员', TENANT: '租户' }

const route = useRoute()
const activeTab = ref(route.query.tab === 'overview' ? 'overview' : 'rooms')
watch(
  () => route.query.tab,
  (tab) => {
    activeTab.value = tab === 'overview' ? 'overview' : 'rooms'
  }
)
const { isMobile } = useBreakpoint()
const loading = ref(false)
const projects = ref([])
const projectId = ref(null)
const tree = ref([])
const selected = ref(emptySelection())
const treeDrawer = ref(false)

function emptySelection() {
  return { type: '', raw: null, key: '', path: null }
}

const treeData = computed(() => buildTree(tree.value))

const overviewHouses = computed(() => {
  const out = []
  for (const project of tree.value) {
    for (const building of project.buildings || []) {
      for (const unit of building.units || []) {
        for (const room of unit.rooms || []) {
          out.push({
            id: room.roomId,
            building_no: building.name,
            unit_no: unit.name,
            room_no: room.roomNo,
            area: room.area,
            status: room.status
          })
        }
      }
    }
  }
  return out
})

function buildTree(nodes) {
  const out = []
  for (const p of nodes) {
    const pNode = {
      key: `p-${p.projectId}`, type: 'project', label: p.projectName, raw: p,
      badge: `${(p.buildings || []).length} 栋`,
      path: { project: p, building: null, unit: null },
      children: []
    }
    for (const b of p.buildings || []) {
      const bNode = {
        key: `b-${b.buildingId}`, type: 'building', label: b.name, raw: b,
        badge: `${(b.units || []).length} 单元`,
        path: { project: p, building: b, unit: null },
        children: []
      }
      for (const u of b.units || []) {
        bNode.children.push({
          key: `u-${u.unitId}`, type: 'unit', label: u.name, raw: u,
          badge: `${(u.rooms || []).length} 间`,
          path: { project: p, building: b, unit: u },
          children: []
        })
      }
      pNode.children.push(bNode)
    }
    out.push(pNode)
  }
  return out
}

function findNodeByKey(nodes, key) {
  for (const node of nodes || []) {
    if (node.key === key) return node
    const found = findNodeByKey(node.children, key)
    if (found) return found
  }
  return null
}

const hasBuildings = computed(() => treeData.value.some((p) => (p.children || []).length > 0))
const currentProject = computed(() => selected.value.path?.project || treeData.value[0]?.raw || null)
const currentProjectLabel = computed(() => currentProject.value?.projectName || currentProject.value?.name || '小区')
const selectedUnit = computed(() => (selected.value.type === 'unit' ? selected.value.raw : null))
const selectedBuilding = computed(() => selected.value.path?.building || null)

function selectNode(node) {
  selected.value = { type: node.type, raw: node.raw, key: node.key, path: node.path }
  if (isMobile.value) treeDrawer.value = false
  if (node.type === 'unit') {
    roomPage.value = 1
    loadRooms()
  } else {
    rooms.value = []
    roomTotal.value = 0
  }
}

function onNodeClick(node) {
  selectNode(node)
}

function onTreeSelect(node) {
  selectNode(node)
}

function selectProjectRoot() {
  const node = treeData.value[0]
  if (node) selectNode(node)
}

function selectBuildingRoot() {
  const b = selected.value.path?.building
  if (!b) return
  const node = findNodeByKey(treeData.value, `b-${b.buildingId}`)
  if (node) selectNode(node)
}

// ---------------- 选中单元后的房间表 ----------------
const rooms = ref([])
const roomTotal = ref(0)
const roomPage = ref(1)
const roomPageSize = ref(10)
const roomsLoading = ref(false)

const roomColumns = [
  { prop: 'roomNo', label: '房间号', width: 110, priority: 'high' },
  { prop: 'area', label: '建筑面积(㎡)', width: 120, priority: 'high', align: 'right' },
  { prop: 'layout', label: '户型', width: 110, priority: 'medium', formatter: (row) => row.layout || '—' },
  { prop: 'roomType', label: '房屋类型', width: 100, priority: 'high', slot: 'roomType' },
  { prop: 'status', label: '状态', width: 110, priority: 'high', slot: 'status' }
]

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

function onRoomPageChange({ page: nextPage, pageSize: nextSize }) {
  roomPage.value = nextPage
  if (nextSize && nextSize !== roomPageSize.value) {
    roomPageSize.value = nextSize
    roomPage.value = 1
  }
  loadRooms()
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
    if (selected.value.key) {
      const node = findNodeByKey(treeData.value, selected.value.key)
      if (node) {
        selected.value = { type: node.type, raw: node.raw, key: node.key, path: node.path }
        if (node.type === 'unit') loadRooms()
      } else {
        selected.value = emptySelection()
        rooms.value = []
        roomTotal.value = 0
      }
    }
  } finally {
    loading.value = false
  }
}

async function onProjectChange() {
  selected.value = emptySelection()
  rooms.value = []
  roomTotal.value = 0
  treeDrawer.value = false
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

function openEditBuilding(nodeOrBuilding) {
  const b = nodeOrBuilding?.raw || nodeOrBuilding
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

async function removeBuilding(nodeOrBuilding) {
  const b = nodeOrBuilding?.raw || nodeOrBuilding
  try {
    await ElMessageBox.confirm(DANGER_CONFIRM.deleteBuilding(b.name), '删除确认', { type: 'warning' })
  } catch {
    return
  }
  try {
    await deleteBuilding(b.buildingId)
    ElMessage.success('已删除')
    await loadTree()
  } catch {
    // 错误提示由请求拦截器统一显示
  }
}

// ---------------- 单元 ----------------
const unitDialog = ref(false)
const unitBuildingId = ref(null)
const unitName = ref('')

function openCreateUnit(nodeOrBuilding) {
  const b = nodeOrBuilding?.raw || nodeOrBuilding
  unitBuildingId.value = b.buildingId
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

async function removeUnit(nodeOrUnit) {
  const u = nodeOrUnit?.raw || nodeOrUnit
  try {
    await ElMessageBox.confirm(DANGER_CONFIRM.deleteUnit(u.name), '删除确认', { type: 'warning' })
  } catch {
    return
  }
  try {
    await deleteUnit(u.unitId)
    ElMessage.success('已删除')
    if (selected.value.type === 'unit' && selected.value.raw.unitId === u.unitId) {
      selected.value = emptySelection()
      rooms.value = []
      roomTotal.value = 0
    }
    await loadTree()
  } catch {
    // 错误提示由请求拦截器统一显示
  }
}

// ---------------- 房间 ----------------
const roomDialog = ref(false)
const editingRoomId = ref(null)
const roomForm = reactive({ roomNo: '', area: null, layout: '', roomType: 'RESIDENTIAL', status: 'VACANT' })

function openCreateRoom() {
  if (!selectedUnit.value) {
    ElMessage.warning('请先在左侧选择一个单元')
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
    ElMessage.warning('建筑面积要大于 0')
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
    await ElMessageBox.confirm(DANGER_CONFIRM.deleteRoom(row.roomNo), '删除确认', {
      type: 'warning', confirmButtonText: '确认删除', cancelButtonText: '取消'
    })
  } catch {
    return
  }
  try {
    await deleteRoom(row.roomId)
    ElMessage.success('已删除')
    if (rooms.value.length === 1 && roomPage.value > 1) roomPage.value -= 1
    await loadRooms()
    await loadTree()
  } catch {
    // 错误提示由请求拦截器统一显示（含 42201 友好文案）
  }
}

// ---------------- 绑定住户（行内小窗） ----------------
const bindDialog = ref(false)
const bindRoom = ref(null)
const ownerKeyword = ref('')
const owners = ref([])
const ownersLoading = ref(false)
const selectedOwnerId = ref(null)
const bindRole = ref('OWNER')
const boundResidents = ref([])
const binding = ref(false)
let ownerSearchTimer = null

const ownerOptions = computed(() => owners.value.filter((owner) => (
  !boundResidents.value.some((resident) => Number(resident.user_id) === Number(owner.id))
)))

async function searchOwners() {
  ownersLoading.value = true
  try {
    const data = await request.get('/admin/users', {
      params: {
        page: 1,
        pageSize: 20,
        userType: 'RESIDENT',
        status: 'ACTIVE',
        keyword: ownerKeyword.value.trim() || undefined
      },
      silentError: true
    })
    // 只展示启用中的住户，禁用/软删账号不出现
    owners.value = (data.list || []).filter((user) => user.status === 'ACTIVE')
  } catch {
    owners.value = []
  } finally {
    ownersLoading.value = false
  }
}

function onOwnerKeywordInput() {
  if (ownerSearchTimer) clearTimeout(ownerSearchTimer)
  ownerSearchTimer = setTimeout(searchOwners, 300)
}

async function loadBoundResidents(roomId) {
  try {
    const data = await request.get(`/admin/houses/${roomId}/residents`)
    // 已解绑（MOVED_OUT）等软删关系不在当前绑定中显示
    boundResidents.value = (data || []).filter((resident) => resident.status === 'ACTIVE')
  } catch {
    boundResidents.value = []
  }
}

async function openBind(row) {
  bindRoom.value = row
  ownerKeyword.value = ''
  selectedOwnerId.value = null
  bindRole.value = 'OWNER'
  bindDialog.value = true
  await Promise.all([searchOwners(), loadBoundResidents(row.roomId)])
}

async function submitBind() {
  if (!selectedOwnerId.value) {
    ElMessage.warning('请选择要绑定的业主')
    return
  }
  if (binding.value || !bindRoom.value) return
  binding.value = true
  try {
    await request.post(`/admin/houses/${bindRoom.value.roomId}/residents`, {
      userId: Number(selectedOwnerId.value),
      role: bindRole.value
    })
    ElMessage.success('已绑定')
    selectedOwnerId.value = null
    await loadBoundResidents(bindRoom.value.roomId)
    await searchOwners()
  } catch {
    // 拦截器已提示
  } finally {
    binding.value = false
  }
}

async function unbindResident(row) {
  if (!bindRoom.value) return
  try {
    await ElMessageBox.confirm(DANGER_CONFIRM.unbindResident(row.real_name || '该住户'), '解绑确认', {
      type: 'warning', confirmButtonText: '确认解绑', cancelButtonText: '取消'
    })
  } catch {
    return
  }
  try {
    await request.delete(`/admin/houses/${bindRoom.value.roomId}/residents/${row.id}`)
    ElMessage.success('已解绑')
    await loadBoundResidents(bindRoom.value.roomId)
    await searchOwners()
  } catch {
    // 拦截器已提示
  }
}

// ---------------- Excel 导入 ----------------
const importDialog = ref(false)
const importFile = ref(null)
const importing = ref(false)
const importResult = ref(null)
const failureDialog = ref(false)

const failureColumns = [
  { prop: 'row', label: '行号', width: 80, priority: 'high' },
  { prop: 'reason', label: '失败原因', minWidth: 200, priority: 'high' }
]

function openImport() {
  if (!selectedUnit.value) {
    ElMessage.warning('请先在左侧选择一个单元')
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
    ElMessage.warning('请选择要导入的 Excel 文件')
    return
  }
  importing.value = true
  try {
    importResult.value = await importRooms(selectedUnit.value.unitId, importFile.value)
    const failedCount = importResult.value.failed?.length || 0
    importDialog.value = false
    await loadRooms()
    await loadTree()
    if (failedCount) ElMessage.warning(`导入完成：成功 ${importResult.value.success} 条，失败 ${failedCount} 条`)
    else ElMessage.success(`导入完成：成功 ${importResult.value.success} 条`)
    failureDialog.value = true
  } finally {
    importing.value = false
  }
}

async function onDownloadTemplate() {
  try {
    await downloadRoomTemplate()
  } catch (e) {
    ElMessage.error(friendlyError(e, { audience: 'admin' }))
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
      <h2 class="page-title">房产档案</h2>
      <p class="page-subtitle">顶部切换小区；左侧小区 → 楼栋 → 单元树，右侧管理房间；房屋总览已并入「总览」tab</p>
    </div>

    <div class="toolbar">
      <el-select v-model="projectId" class="project-select" placeholder="选择小区" @change="onProjectChange">
        <el-option v-for="p in projects" :key="p.id" :label="p.name" :value="p.id" />
      </el-select>
      <el-button type="primary" @click="openCreateBuilding">新增楼栋</el-button>
      <el-button @click="openImport">Excel 导入</el-button>
      <el-button link type="primary" @click="onDownloadTemplate">下载导入模板</el-button>
      <el-button @click="loadTree">刷新</el-button>
    </div>

    <el-tabs v-model="activeTab" class="archive-tabs">
      <el-tab-pane label="房间" name="rooms">
    <!-- 移动端：树改为抽屉入口 -->
    <div v-if="isMobile" class="mobile-tree-bar">
      <el-button type="primary" plain @click="treeDrawer = true">
        <AppIcon name="layers" :size="16" />
        <span class="tree-trigger-text">选择楼栋 / 单元</span>
      </el-button>
      <span class="mobile-selected">
        {{ selectedUnit ? selectedUnit.name : selectedBuilding ? selectedBuilding.name + ' 栋' : currentProjectLabel }}
      </span>
    </div>

    <div class="layout">
      <!-- 左侧树（桌面） -->
      <el-card v-if="!isMobile" class="tree-card" shadow="never">
        <template #header>
          <div class="tree-card-head">
            <span>房产层级</span>
            <el-tag size="small" type="info" effect="plain">{{ treeData[0]?.children?.length || 0 }} 栋</el-tag>
          </div>
        </template>
        <PropertyTree
          :nodes="treeData"
          :selected-key="selected.key"
          :loading="loading"
          @select="onNodeClick"
          @create-building="openCreateBuilding"
          @edit-building="openEditBuilding"
          @delete-building="removeBuilding"
          @create-unit="openCreateUnit"
          @delete-unit="removeUnit"
        />
      </el-card>

      <!-- 右侧房间 -->
      <el-card class="rooms-card" shadow="never">
        <template #header>
          <div class="rooms-head">
            <el-breadcrumb separator="/" class="rooms-crumb">
              <el-breadcrumb-item>
                <button
                  type="button"
                  class="crumb-link"
                  :disabled="!currentProject"
                  @click="selectProjectRoot"
                >{{ currentProjectLabel }}</button>
              </el-breadcrumb-item>
              <el-breadcrumb-item v-if="selectedBuilding">
                <button type="button" class="crumb-link" @click="selectBuildingRoot">
                  {{ selectedBuilding.name }} 栋
                </button>
              </el-breadcrumb-item>
              <el-breadcrumb-item v-if="selectedUnit">{{ selectedUnit.name }}</el-breadcrumb-item>
            </el-breadcrumb>
            <div class="grow" />
            <el-button type="primary" size="small" :disabled="!selectedUnit" @click="openCreateRoom">
              新增房间
            </el-button>
          </div>
        </template>

        <el-empty
          v-if="!selectedUnit"
          :description="hasBuildings ? (isMobile ? '请点击上方选择单元查看房间' : '请选择单元查看房间') : '该小区暂无楼栋'"
          :image-size="70"
        >
          <p class="empty-hint">
            {{ hasBuildings ? (isMobile ? '点击「选择楼栋 / 单元」切换' : '在左侧房产层级中选择单元') : '先建楼栋，再建单元和房间' }}
          </p>
          <el-button v-if="!hasBuildings" type="primary" plain @click="openCreateBuilding">新增楼栋</el-button>
        </el-empty>

        <ResponsiveTable
          v-else
          :columns="roomColumns"
          :data="rooms"
          :loading="roomsLoading"
          row-key="roomId"
          empty-text="该单元暂无房间"
          empty-hint="点击「新增房间」逐个创建，或使用「Excel 导入」批量导入"
          :pagination="{ page: roomPage, pageSize: roomPageSize, total: roomTotal, pageSizes: [10, 20, 50] }"
          :hide-on-single-page="true"
          :actions-width="190"
          @page-change="onRoomPageChange"
        >
          <template #roomType="{ row }">{{ label(ROOM_TYPE, row.roomType) }}</template>
          <template #status="{ row }">
            <StatusBadge module="ROOM" :status="row.status" size="sm" />
          </template>
          <template #actions="{ row }">
            <div class="row-actions">
              <el-button link type="primary" @click="openEditRoom(row)">编辑</el-button>
              <el-button link type="primary" @click="openBind(row)">绑定住户</el-button>
              <el-button link type="danger" @click="removeRoom(row)">删除</el-button>
            </div>
          </template>
          <template #empty-action>
            <el-button type="primary" plain size="small" @click="openCreateRoom">新增房间</el-button>
          </template>
        </ResponsiveTable>
      </el-card>
    </div>
      </el-tab-pane>
      <el-tab-pane label="总览" name="overview">
        <AdminHouseOverviewView embedded :houses="overviewHouses" />
      </el-tab-pane>
    </el-tabs>

    <!-- 移动端树抽屉 -->
    <el-drawer
      v-if="isMobile"
      v-model="treeDrawer"
      direction="ltr"
      size="86%"
      title="房产层级"
      class="property-tree-drawer"
    >
      <PropertyTree
        :nodes="treeData"
        :selected-key="selected.key"
        :loading="loading"
        @select="onTreeSelect"
        @create-building="openCreateBuilding"
        @edit-building="openEditBuilding"
        @delete-building="removeBuilding"
        @create-unit="openCreateUnit"
        @delete-unit="removeUnit"
      />
    </el-drawer>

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
            <el-option v-for="opt in statusOptions('ROOM').filter((o) => o.value !== 'NORMAL')" :key="opt.value" :label="opt.label" :value="opt.value" />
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
        同一单元下房间号重复或格式不合法的行会失败，其余行正常导入；失败行将在导入后以明细弹窗展示。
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
      <template #footer>
        <el-button @click="importDialog = false">关闭</el-button>
        <el-button type="primary" :loading="importing" @click="doImport">开始导入</el-button>
      </template>
    </el-dialog>

    <!-- 导入失败明细（手机底部抽屉 / PC 居中弹窗） -->
    <ResponsiveSheet v-model="failureDialog" title="导入结果" width="560px" drawer-size="78%">
      <el-alert
        v-if="importResult"
        :closable="false"
        :type="importResult.failed?.length ? 'warning' : 'success'"
        show-icon
        :title="`共 ${importResult.total} 行：成功 ${importResult.success} 条，失败 ${importResult.failed?.length || 0} 条`"
      />
      <h4 v-if="importResult?.failed?.length" class="failure-title">失败明细</h4>
      <ResponsiveTable
        class="failure-table"
        :columns="failureColumns"
        :data="importResult?.failed || []"
        row-key="row"
        empty-text="没有失败明细"
        :actions-column="false"
      />
      <template #footer>
        <el-button type="primary" @click="failureDialog = false">知道了</el-button>
      </template>
    </ResponsiveSheet>

    <!-- 行内绑定住户：小窗搜索业主，不跳页 -->
    <ResponsiveSheet v-model="bindDialog" title="绑定住户" width="480px" drawer-size="78%">
      <template v-if="bindRoom">
        <div class="bind-room">
          房间：{{ selectedBuilding?.name || '' }} {{ selectedBuilding ? '栋' : '' }} {{ selectedUnit?.name || '' }} {{ bindRoom.roomNo }}
        </div>

        <div class="bind-section">
          <div class="bind-label">当前已绑定住户</div>
          <div v-if="boundResidents.length" class="bound-list">
            <div v-for="resident in boundResidents" :key="resident.id" class="bound-item">
              <div class="bound-main">
                <strong>{{ resident.real_name || '住户' }}</strong>
                <span>{{ resident.phone || '' }} · {{ ROLE_TEXT[resident.role] || resident.role }}</span>
              </div>
              <el-button link type="danger" @click="unbindResident(resident)">解绑</el-button>
            </div>
          </div>
          <p v-else class="bind-empty">暂无绑定住户</p>
        </div>

        <div class="bind-section">
          <div class="bind-label">搜索业主（仅启用中的住户）</div>
          <el-input
            v-model="ownerKeyword"
            placeholder="输入姓名或手机号搜索"
            clearable
            @input="onOwnerKeywordInput"
            @keyup.enter="searchOwners"
          >
            <template #append>
              <el-button @click="searchOwners">搜索</el-button>
            </template>
          </el-input>
          <div v-loading="ownersLoading" class="owner-list">
            <button
              v-for="owner in ownerOptions"
              :key="owner.id"
              type="button"
              class="owner-item"
              :class="{ 'is-active': Number(selectedOwnerId) === Number(owner.id) }"
              @click="selectedOwnerId = owner.id"
            >
              <span class="owner-main">
                <strong>{{ owner.realName || `住户 #${owner.id}` }}</strong>
                <span>{{ owner.phone || '—' }}</span>
              </span>
              <AppIcon v-if="Number(selectedOwnerId) === Number(owner.id)" name="check" :size="16" />
            </button>
            <p v-if="!ownersLoading && !ownerOptions.length" class="bind-empty">
              {{ ownerKeyword.trim() ? '没有找到可绑定的业主' : '暂无可绑定住户' }}
            </p>
          </div>
          <div class="bind-role-row">
            <span class="bind-label">绑定角色</span>
            <el-select v-model="bindRole" style="width: 150px">
              <el-option label="业主" value="OWNER" />
              <el-option label="家庭成员" value="FAMILY" />
              <el-option label="租户" value="TENANT" />
            </el-select>
          </div>
        </div>
      </template>
      <template #footer>
        <el-button @click="bindDialog = false">关闭</el-button>
        <el-button
          type="primary"
          :loading="binding"
          :disabled="!selectedOwnerId"
          @click="submitBind"
        >绑定</el-button>
      </template>
    </ResponsiveSheet>
  </div>
</template>

<style scoped>
.page { display: flex; flex-direction: column; gap: var(--pms-spacing-16); }
.toolbar { display: flex; gap: var(--pms-spacing-8); align-items: center; flex-wrap: wrap; }
.project-select { width: 220px; }
.tree-card-head { display: flex; align-items: center; justify-content: space-between; gap: var(--pms-spacing-8); }
.layout { display: flex; gap: var(--pms-spacing-16); align-items: flex-start; }
.tree-card { width: 320px; flex: 0 0 320px; }
.rooms-card { flex: 1; min-width: 0; }
.rooms-head { display: flex; align-items: center; gap: var(--pms-spacing-8); flex-wrap: wrap; }
.rooms-crumb { min-width: 0; }
.crumb-link {
  border: 0;
  background: transparent;
  padding: 0;
  color: var(--pms-color-text-secondary);
  font-size: var(--pms-font-size-14);
  cursor: pointer;
}
.crumb-link:hover:not(:disabled) { color: var(--pms-color-primary); }
.crumb-link:disabled { cursor: default; color: var(--pms-color-text-placeholder); }
.grow { flex: 1; }
.empty-hint {
  margin: 0 0 var(--pms-spacing-8);
  color: var(--pms-color-text-muted);
  font-size: var(--pms-font-size-12);
}
.mobile-tree-bar {
  display: flex;
  align-items: center;
  gap: var(--pms-spacing-8);
  flex-wrap: wrap;
}
.mobile-selected {
  color: var(--pms-color-text-muted);
  font-size: var(--pms-font-size-12);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  min-width: 0;
}
.tree-trigger-text { margin-left: var(--pms-spacing-4); }
.hint { color: var(--pms-color-text-muted); font-size: var(--pms-font-size-12); line-height: 1.7; margin: 0 0 var(--pms-spacing-12); }
.failure-table { margin-top: var(--pms-spacing-12); }
.failure-title { margin: var(--pms-spacing-12) 0 var(--pms-spacing-4); font-size: var(--pms-font-size-14); color: var(--pms-color-text); }
.archive-tabs :deep(.el-tabs__header) { margin-bottom: var(--pms-spacing-12); }
.row-actions { display: inline-flex; align-items: center; gap: var(--pms-spacing-4); flex-wrap: wrap; }
.row-actions :deep(.el-button) { padding: 0; height: auto; }
.bind-room {
  margin-bottom: var(--pms-spacing-12);
  padding: var(--pms-spacing-8) var(--pms-spacing-12);
  border-radius: var(--pms-radius-md);
  background: var(--pms-color-surface-muted);
  color: var(--pms-color-text-secondary);
  font-size: var(--pms-font-size-12);
}
.bind-section { margin-bottom: var(--pms-spacing-16); }
.bind-label { margin-bottom: var(--pms-spacing-8); color: var(--pms-color-text-secondary); font-size: var(--pms-font-size-12); font-weight: var(--pms-font-weight-medium); }
.bind-empty { margin: var(--pms-spacing-8) 0 0; color: var(--pms-color-text-muted); font-size: var(--pms-font-size-12); }
.bound-list { display: flex; flex-direction: column; gap: var(--pms-spacing-8); }
.bound-item { display: flex; align-items: center; justify-content: space-between; gap: var(--pms-spacing-8); padding: var(--pms-spacing-8) var(--pms-spacing-12); border: 1px solid var(--pms-color-border); border-radius: var(--pms-radius-md); }
.bound-main { display: flex; flex-direction: column; gap: 2px; min-width: 0; }
.bound-main span { color: var(--pms-color-text-muted); font-size: var(--pms-font-size-12); }
.owner-list { display: flex; flex-direction: column; gap: var(--pms-spacing-8); max-height: 220px; overflow-y: auto; margin-top: var(--pms-spacing-8); }
.owner-item { display: flex; align-items: center; justify-content: space-between; gap: var(--pms-spacing-8); width: 100%; padding: var(--pms-spacing-8) var(--pms-spacing-12); border: 1px solid var(--pms-color-border); border-radius: var(--pms-radius-md); background: var(--pms-color-surface); text-align: left; cursor: pointer; }
.owner-item.is-active { border-color: var(--pms-color-primary); background: var(--pms-color-primary-soft); color: var(--pms-color-primary); }
.owner-main { display: flex; flex-direction: column; gap: 2px; min-width: 0; }
.owner-main span { color: var(--pms-color-text-muted); font-size: var(--pms-font-size-12); }
.bind-role-row { display: flex; align-items: center; gap: var(--pms-spacing-12); margin-top: var(--pms-spacing-12); }
.bind-role-row .bind-label { margin-bottom: 0; }
@media (max-width: 900px) {
  .layout { flex-direction: column; }
  .tree-card { width: 100%; flex: 1 1 auto; }
}
@media (max-width: 767.98px) {
  .project-select { width: 100%; }
  .toolbar :deep(.el-button) { flex: 0 0 auto; }
  .rooms-head { align-items: flex-start; }
  .rooms-crumb { width: 100%; }
  .rooms-head :deep(.el-button) { flex: 1; }
}
</style>

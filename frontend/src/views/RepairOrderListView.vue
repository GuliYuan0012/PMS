<script setup>
import { onMounted, ref, watch } from 'vue'
import { listRepairOrders } from '@/api/repair'
import { ORDER_CATEGORY, label } from '@/utils/labels'
import StatusBadge from '@/components/StatusBadge.vue'

const loading = ref(false)
const list = ref([])
const total = ref(0)
const page = ref(1)
const pageSize = ref(9)
const sort = ref('comprehensive')
const keyword = ref('')

const levelType = {
  新手: 'info',
  良好: '',
  优秀: 'success',
  卓越: 'warning'
}

async function load() {
  loading.value = true
  try {
    const data = await listRepairOrders({
      page: page.value,
      pageSize: pageSize.value,
      sort: sort.value,
      keyword: keyword.value || undefined
    })
    list.value = data.list
    total.value = data.total
  } finally {
    loading.value = false
  }
}

watch([sort, page], load)
onMounted(load)
</script>

<template>
  <div class="page">
    <div class="page-head">
      <h2 class="page-title">工单列表</h2>
      <p class="page-subtitle">综合排序综合卖家信用与最新进度</p>
    </div>
    <div class="toolbar">
      <el-radio-group v-model="sort" size="default">
        <el-radio-button label="comprehensive">综合排序</el-radio-button>
        <el-radio-button label="latest">最新发布</el-radio-button>
        <el-radio-button label="price_asc">费用从低到高</el-radio-button>
      </el-radio-group>
      <el-input
        v-model="keyword"
        placeholder="搜索描述"
        clearable
        class="search-input"
        @keyup.enter="page = 1; load()"
      />
    </div>

    <el-skeleton v-if="loading" :rows="4" animated />
    <el-empty v-else-if="!list.length" description="暂无工单" />
    <div v-else class="grid">
      <el-card v-for="item in list" :key="item.id" shadow="hover" class="card">
        <div class="card-head">
          <span class="title">{{ label(ORDER_CATEGORY, item.category) }}</span>
          <el-tag v-if="item.sellerLevel" :type="levelType[item.sellerLevel] || ''" effect="dark" round size="small">
            {{ item.sellerLevel }}
          </el-tag>
          <el-tag v-else type="info" effect="plain" size="small">待派单</el-tag>
        </div>
        <p class="desc">{{ item.description }}</p>
        <div class="meta">
          <StatusBadge module="REPAIR_ORDER" :status="item.status" size="sm" />
          <span>材料费：¥{{ ((item.materialFeeFen || 0) / 100).toFixed(2) }}</span>
        </div>
      </el-card>
    </div>

    <el-pagination
      v-if="total > pageSize"
      v-model:current-page="page"
      :page-size="pageSize"
      :total="total"
      layout="prev, pager, next"
      class="pager"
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
.toolbar {
  display: flex;
  justify-content: space-between;
  gap: var(--pms-spacing-12);
  flex-wrap: wrap;
}
.search-input {
  width: 220px;
}
.grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(260px, 1fr));
  gap: var(--pms-spacing-16);
}
.card-head { display: flex; justify-content: space-between; align-items: center; margin-bottom: 8px; gap: 8px; }
.title { font-weight: var(--pms-font-weight-semibold); }
.desc {
  color: var(--pms-color-text-secondary);
  font-size: var(--pms-font-size-14);
  min-height: 40px;
  margin: 0 0 8px;
  word-break: break-word;
}
.meta {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  color: var(--pms-color-text-muted);
  font-size: var(--pms-font-size-12);
}
.pager { justify-content: center; }

/* <768：单列卡片 */
@media (max-width: 767.98px) {
  .page { max-width: none; }
  .grid { grid-template-columns: 1fr; gap: var(--pms-spacing-12); }
  .search-input { width: 100%; }
  .toolbar :deep(.el-radio-group) {
    display: flex;
    width: 100%;
    overflow-x: auto;
    padding-bottom: 2px;
  }
  .toolbar :deep(.el-radio-button) { flex: 0 0 auto; }
  .meta { justify-content: space-between; }
}
</style>

<script setup>
import { onMounted, ref, watch } from 'vue'
import { listRepairOrders } from '@/api/repair'
import { ORDER_CATEGORY, ORDER_STATUS, label } from '@/utils/labels'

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
        style="width: 220px"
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
          <span>状态：{{ label(ORDER_STATUS, item.status) }}</span>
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
.page { display: flex; flex-direction: column; gap: 16px; }
.toolbar { display: flex; justify-content: space-between; gap: 12px; flex-wrap: wrap; }
.grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(260px, 1fr)); gap: 16px; }
.card-head { display: flex; justify-content: space-between; align-items: center; margin-bottom: 8px; }
.title { font-weight: 600; }
.desc { color: #606266; font-size: 14px; min-height: 40px; margin: 0 0 8px; }
.meta { display: flex; justify-content: space-between; color: #909399; font-size: 12px; }
.pager { justify-content: center; }
</style>
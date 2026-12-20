<script setup>
import { useRouter } from 'vue-router'
import ErrorState from '@/components/ErrorState.vue'

const router = useRouter()
</script>

<template>
  <ErrorState
    code="404"
    icon="compass"
    title="页面走丢了"
    description="你访问的页面不存在或已被移除，请检查地址是否正确，或返回首页继续浏览。"
  >
    <el-button type="primary" @click="router.push('/')">返回首页</el-button>
    <el-button @click="router.back()">返回上一页</el-button>
  </ErrorState>
</template>

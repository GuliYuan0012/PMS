<script setup>
import { useRouter } from 'vue-router'
import ErrorState from '@/components/ErrorState.vue'

const router = useRouter()
</script>

<template>
  <ErrorState
    code="403"
    icon="shield"
    title="没有访问权限"
    description="当前账号角色无法访问该页面，如需访问请联系管理员调整权限，或返回首页。"
  >
    <el-button type="primary" @click="router.push('/')">返回首页</el-button>
    <el-button @click="router.back()">返回上一页</el-button>
  </ErrorState>
</template>

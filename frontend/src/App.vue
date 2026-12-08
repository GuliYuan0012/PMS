<script setup>
import AppHeader from '@/components/AppHeader.vue'
</script>

<template>
  <div class="app-shell">
    <AppHeader />
    <main class="app-main">
      <router-view />
    </main>
  </div>
</template>

<style>
* {
  box-sizing: border-box;
}
body {
  margin: 0;
  font-family: -apple-system, "Microsoft YaHei", "PingFang SC", sans-serif;
  background: #f5f7fa;
  color: #303133;
}
.app-shell {
  min-height: 100vh;
}
.app-main {
  padding: 32px;
  max-width: 960px;
  margin: 0 auto;
}
</style>

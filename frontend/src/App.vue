<script setup>
</script>

<template>
  <div class="app-shell">
    <header class="app-header">
      <h1>物业管理系统</h1>
      <span class="app-tag">PMS</span>
    </header>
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
.app-header {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 16px 32px;
  background: #fff;
  border-bottom: 1px solid #e4e7ed;
}
.app-header h1 {
  margin: 0;
  font-size: 18px;
  font-weight: 600;
}
.app-tag {
  padding: 2px 8px;
  font-size: 12px;
  color: #409eff;
  background: #ecf5ff;
  border-radius: 4px;
}
.app-main {
  padding: 32px;
  max-width: 960px;
  margin: 0 auto;
}
</style>

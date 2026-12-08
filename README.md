# PMS 物业管理系统

> 本项目处于脚手架阶段，代码骨架待补充。

## 技术栈

- 后端：Spring Boot（`backend/`）
- 前端：Vue 3 + Vite（`frontend/`）

## 目录结构

```
PMS/
├── backend/               后端服务（Maven）
├── frontend/              前端工程（Vite）
├── uploads/               本地文件上传目录（不纳入版本管理）
├── backups/               数据备份目录（不纳入版本管理）
└── .gitignore
```

## 本地运行

```bash
# 后端
cd backend && mvn spring-boot:run

# 前端
cd frontend && npm install && npm run dev
```

## 分支约定

- `main`：稳定分支，可直接部署
- 功能开发从 `main` 切出 `feature/xxx`，合并前跑通构建

这是一行用于回滚演练的测试文字。

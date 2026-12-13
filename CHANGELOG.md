# 变更记录

遵循 [Keep a Changelog](https://keepachangelog.com/zh-CN/1.1.0/) 风格，
版本号在真正发布前统一用 `Unreleased` 占位。

## [Unreleased]

## [1.0.1] - 2026-12-13

### Added

- 「我的账单」模块：`GET /api/bills/my`（按状态过滤）、`GET /api/bills/{id}`（归属校验），前端支持一键缴费
- 「我的报修」模块：`POST /api/repair-orders/{id}/cancel`（住户撤销），前端支持新建/撤销与等级徽章
- 管理端页面补齐：工单管理、费用管理、用户管理、权限配置、基础数据（房屋/住户/费用项）
- 按月批量出账：`POST /api/admin/bills/generate`（按面积/固定计费，重复出账自动跳过）与账单查询
- 用户管理接口：分页搜索、角色/状态过滤、启用禁用（写 `audit_logs`）
- 权限矩阵接口：`GET/PUT /api/admin/permissions`，新增权限点 `role:assign`（`V11`）
- 基础数据接口：房屋新增/查询、住户绑定/解绑、费用项 CRUD
- 审计日志 `AuditLogService`（工单通过/驳回、支付确认/驳回、用户状态变更）
- `POST /api/admin/ranking-config/recalculate` 手动触发全量重算
- 前端统一主题：`styles/theme.css`，美化登录页、顶栏与各业务页面

### Fixed

- 缴费接口 IDOR：`createIntent` 增加房屋归属校验
- 支付单 `createdAt` 始终为 null（`insertable=false`，保存后 `entityManager.refresh`）
- 举报裁定权限收紧为 `review:moderate`（`V10__review_moderate.sql`），仅超管可裁定
- 解绑住户状态与库约束对齐（`MOVED_OUT` 而非 `INACTIVE`）
- ADMIN 补齐基础数据所需权限（`V12__basic_data_perms.sql`）
- 前端表格固定列宽，避免文字挤压导致页数膨胀

### Changed

- 测试：新增 `BillApiTest`、`RepairCancelTest`、`AdminUserApiTest`、`PermissionAdminApiTest`、
  `BasicDataApiTest`、`BillAdminApiTest`、`PaymentToBillFlowTest`，总数 107 → 124
- `docs/05-接口清单.md` 新增 §3.12 我的账单、§3.13 我的报修，并补 `channel` 查询参数说明
- `docs/03-数据库.md` 新增 §十一 迁移记录（V1~V12）
- `docs/06-测试报告.md` 更新为 124 个用例全绿

### Notes

- 安全加固（令牌校验账号状态）曾尝试提交但因测试夹具问题回滚，见提交 `513347c` / `7c0f6ad`

## [1.0.0] - 2026-12-09

### Added

- 三阶段 Dockerfile（node:20-slim → maven:3.9-eclipse-temurin-21 → eclipse-temurin:21-jre）
- `docker-compose.yml`：MySQL 8.0（健康检查、utf8mb4、数据卷）+ 应用（依赖健康后启动、8080、上传/日志卷）
- `docs/07-部署.md`（Ubuntu 新手部署指南）、`docs/09-目录说明.md`
- `scripts/backup.sh`：数据库与上传目录备份，保留 7 天
- `scripts/seed-demo.sh`：演示数据（评价 + 触发评分重算）

### Fixed

- 缴费接口 IDOR：`createIntent` 增加房屋归属校验
- 测试库端口被 `.env` 的 `DB_PORT` 带偏（固定 3306）
- SPA 兜底改用 Filter，并在 `SecurityConfig` 放行非 `/api` 的 GET 前端路由

### Changed

- 配置全部外部化：端口、MySQL、JWT、上传目录均走环境变量
- `.env.example` 重写，每项带中文注释

## [0.8.0] - 2026-12-09

### Added

- 登录失败锁定：连续 5 次失败锁 10 分钟（`V9__login_lock.sql`）
- 安全响应头：`X-Content-Type-Options`、`X-Frame-Options`、`X-XSS-Protection`、HSTS、CSP
- 请求体限制：非 multipart 请求 > 100KB 返回 413 / `40002`
- `RequestIdFilter` + MDC，日志格式打印 `requestId`
- `docs/06-测试报告.md`

### Changed

- `SecurityConfig` 增加安全头配置


## [0.7.0] - 2026-12-09

### Added

- 卖家评分：`SellerStatsService`（防刷汇总）、`SellerScoreCalculator`（五维纯函数）、`SellerScoreService`（重算 + 每日 3 点定时任务）
- 排名配置管理：`GET/PUT /api/admin/ranking-config`，五维权重校验、`audit_logs` 留痕、保存后全量重算
- 信用查询：`GET /api/me/score`（总分 + 五维度 + 改进建议）
- 评价举报最小版：提交举报、管理员标记成立/不成立，成立即触发重算
- 工单列表综合排序（`comprehensive` / `latest` / `price_asc`），DTO 只返回等级不返回分数
- Vue：工单列表页（等级徽章）、我的信用页（进度条）、排名配置页（滑块）

### Changed

- 评分公式升级为五维加权（`V8`），锚点更新：新卖家 36.0 / 活跃卖家 89.2
- 数据库迁移 `V5`~`V8`：卖家排名表、评价举报表、排序权重、排名权限点

### Added（文档）

- `docs/08-卖家排名.md`、`skills/api-testing`、`skills/api-development`


### Added

- 项目目录骨架：`docs/`、`skills/`、`prompts/`、`frontend/`、`backend/`
- 根文档：`README.md`、`RULES.md`、`prompt-log.md`、`CHANGELOG.md`
- 需求全景图：`docs/00-全景图.md`（角色 / 模块 / 数据 / 外部能力 / 上线风险）
- 忽略规则：`.gitignore`（构建产物、依赖、IDE、环境变量、运行数据）

### Changed

- `README.md` 由脚手架说明改写为项目简介 + 目录约定

### Notes

- 当前无任何业务代码，前端与后端目录仅保留 `.gitkeep` 占位。

---

## [0.0.1] - 2026-12-08

### Added

- Git 仓库初始化（`main` 分支），忽略规则首次落地
- 项目说明文档 `README.md`

### Fixed

- F: 盘不记录文件所有权导致的 `dubious ownership`，已加入 `safe.directory`

Later 版本请按 `Added / Changed / Fixed / Removed / Security` 分类追加。

# 变更记录

遵循 [Keep a Changelog](https://keepachangelog.com/zh-CN/1.1.0/) 风格，
版本号在真正发布前统一用 `Unreleased` 占位。

## [Unreleased]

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

# 变更记录

遵循 [Keep a Changelog](https://keepachangelog.com/zh-CN/1.1.0/) 风格，
版本号在真正发布前统一用 `Unreleased` 占位。

## [Unreleased]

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

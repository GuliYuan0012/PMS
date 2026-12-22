# PMS 物业管理系统

面向 **小区住户** 与 **物业管理人员** 的社区服务与经营管理平台。系统把缴费、报修、访客、巡检、公告等原本依赖微信群和纸质台账的事务，变成有状态、有责任人、有时限、可追溯的业务记录。

- 远程仓库：<https://github.com/GuliYuan0012/PMS>
- 技术栈：Spring Boot 4.1.3 + Java 21 + MySQL 8 + Maven；Vue 3 + Vite 6 + Element Plus + Pinia + ECharts
- 部署方式：Docker Compose（`pms-app` + `pms-mysql`）
- 在线演示：<http://118.178.168.26:8080>

## 在线演示

- 访问地址：<http://118.178.168.26:8080>
- 部署环境：阿里云 ECS 华东1（杭州），Ubuntu 24.04，Docker Compose（`pms-app` + `pms-mysql`）
- 当前状态：课程验收演示环境，使用 `dev` 演示数据；域名与 HTTPS 待 ICP 备案后启用
- 默认账号：住户 `13900000001`、物业员工 `13900000101`、系统管理员 `13900000102`，密码均为 `Test@1234`

## 当前进度

截至 2026-12-22，系统已完成以下阶段：

- **工程与架构**：Spring Boot 4.1.3 + Java 21 + MySQL 8 后端，Vue 3 + Vite 6 + Element Plus 前端，前后端分离，三阶段 Dockerfile + Docker Compose 一键部署；
- **住户端**：登录注册、首页待办与快捷入口、报修提交/进度/评价、账单与缴费、访客预约、发票申请、公告与消息、个人中心与信用等级；
- **物业员工端**：工作台今日待办、工单派单/驳回/批量处理、缴费流水确认/驳回、访客审核、巡检任务、公告管理；
- **系统管理员端**：房产档案（小区→楼栋→单元→房间、绑定住户、Excel 导入）、合同、一键出账、财务报表、经营看板、用户/权限、排名配置、配置中心、定时任务、登录日志；
- **质量与交付**：后端 306 项自动化测试通过；前端 `npm run build` 通过；Flyway 40 个迁移脚本、53 张业务表；GitHub 已保留 100+ 次分阶段提交与 `v1.5.0` 标签；
- **范围说明**：停车管理、审计日志的前端页面入口已移除，后端接口、权限点、定时任务与历史数据保留。

后续计划：域名备案后配置 HTTPS 访问；接入真实支付/短信通道；继续优化移动端交互与生产监控。

## 功能概览

| 角色 | 主要功能 |
|---|---|
| 住户 `RESIDENT` | 首页待办与快捷入口、报修提交/进度/评价、账单与缴费、访客预约、发票申请、公告通知、站内消息、个人中心与信用等级 |
| 员工 `STAFF` | 工作台今日待办、工单派单/驳回/批量处理、缴费流水确认/驳回、访客审核、巡检任务、公告管理 |
| 超管 `ADMIN` | 员工全部能力，另含房产档案（小区→楼栋→单元→房间）、合同、一键出账、财务报表、经营看板、用户/权限、排名配置、配置中心、定时任务、登录日志 |

核心业务闭环：

1. 住户提交报修 → 员工派单/驳回 → 维修处理 → 住户验收/评价；
2. 物业出账 → 住户选择支付方式缴费 → 员工确认/驳回流水 → 账单状态更新；
3. 住户预约访客 → 员工审核 → 访客预约码状态流转；
4. 房产档案维护小区/楼栋/单元/房间，并在房间行内绑定/解绑住户与批量导入。

## 技术栈

| 类别 | 选型 |
|---|---|
| 后端 | Java 21、Spring Boot 4.1.3、Spring Security、JWT、Spring Data JPA、JdbcTemplate、Flyway |
| 数据库 | MySQL 8（utf8mb4）；Flyway 管理 40 个版本化迁移脚本 |
| 前端 | Vue 3.5、Vite 6、Element Plus 2.9、Pinia 2.3、Vue Router 4、Axios、ECharts |
| 构建与部署 | Maven 3.10、npm、Docker Compose |
| 测试 | JUnit / MockMvc，后端自动化测试 306 项 |

## 目录结构

```text
PMS/
├── backend/                 # Spring Boot 后端
│   ├── src/main/java/com/pms/
│   │   ├── controller/      # REST 接口
│   │   ├── service/         # 业务逻辑
│   │   ├── repository/      # JPA 仓储
│   │   ├── entity/ dto/     # 实体与请求/响应模型
│   │   ├── security/        # JWT、RBAC、数据范围
│   │   ├── audit/ sms/ job/ # 审计、短信、定时任务
│   │   └── config/ common/  # 配置、通用组件
│   └── src/main/resources/db/migration/  # Flyway SQL 迁移
├── frontend/                # Vue 3 前端
│   ├── src/views/           # 住户端/管理端页面
│   ├── src/components/      # 公共组件（响应式表格、空态、弹窗等）
│   ├── src/api/             # 接口封装
│   ├── src/router/          # 路由与角色守卫
│   └── src/config/          # 菜单、状态文案、错误文案
├── docs/                    # 需求、架构、权限、数据库与验收记录
├── scripts/                 # 数据库账号、备份、演示数据脚本
├── Dockerfile / docker-compose.yml
└── README.md
```

## 快速开始（Docker Compose，推荐）

```bash
# 1. 复制并修改环境变量（生产环境必须替换密钥与密码）
cp .env.example .env

# 2. 构建并启动 MySQL 8 + 应用
docker compose up -d --build

# 3. 查看状态与健康检查
docker compose ps
curl http://localhost:8080/api/health
```

启动完成后访问 <http://localhost:8080>。`pms-app` 与 `pms-mysql` 均显示 `healthy` 即就绪。数据库表结构与演示数据由 Flyway 迁移和 `dev` 配置下的 `DataSeeder` 自动准备。

## 本地开发

```bash
# 后端
cd backend
mvn spring-boot:run

# 前端（另开终端）
cd frontend
npm install
npm run dev
```

后端默认监听 `8080`，前端 Vite 开发服务器按 `vite.config.js` 代理 `/api`。数据库连接、JWT 密钥等配置参考 `.env.example` 与 `backend/src/main/resources/application*.yml`。

## 默认测试账号

| 角色 | 手机号 | 密码 |
|---|---|---|
| 住户 | `13900000001` | `Test@1234` |
| 物业员工 | `13900000101` | `Test@1234` |
| 系统管理员 | `13900000102` | `Test@1234` |

> 以上账号仅用于开发/演示环境；`SPRING_PROFILES_ACTIVE=prod` 时不写入演示种子数据。

## 数据库初始化

- 完整表结构位于 `backend/src/main/resources/db/migration/`，共 40 个 Flyway 脚本（53 张表、权限点、状态机、定时任务与演示配置）。
- 首次启动时 Flyway 自动执行迁移；干净环境可用 `docker compose down -v` 后重新启动。
- 数据库账号初始化脚本见 `scripts/init-db-account.sql`。

## 测试与构建

```bash
# 后端测试
cd backend
mvn -B test          # 306 tests, 0 failures

# 前端构建
cd frontend
npm run build

# 后端打包
cd ../backend
mvn -B package
```

## 关键设计

- **RBAC 与数据范围**：`RESIDENT / STAFF / ADMIN` 三类角色，权限点 + 项目数据范围过滤；前端路由守卫与后端 `@PreAuthorize` 双重校验。
- **状态流转**：报修、账单、支付、访客、巡检、合同、装修均通过统一状态机与状态映射展示中文文案；员工与住户使用不同场景文案。
- **审计与敏感配置**：关键写操作统一写入 `audit_logs`；`sys_config.encrypted=1` 的配置使用 AES-256-GCM 密文存储，列表仅回显掩码。
- **导入导出**：房产档案支持 Excel 批量导入与失败明细；登录日志、财务报表支持 Excel 导出。
- **体验一致性**：响应式表格/卡片、可关闭页面说明、空态区分「无数据/筛选无结果」、关键操作二次确认与 loading 防重复。

## 文档索引

- 全景图：`docs/00-全景图.md`
- 需求与权限：`docs/01-需求.md`、`docs/04-权限.md`、`docs/15-权限与数据范围矩阵.md`
- 架构与数据库：`docs/02-架构.md`、`docs/03-数据库.md`、`docs/05-接口清单.md`
- 部署：`docs/07-部署.md`
- 测试与验收：`docs/06-测试报告.md`、`docs/52-新用户视角验收报告.md`、`docs/53-员工日常操作验收报告.md`

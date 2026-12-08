# 工作规则

每次动手前先读本文件。规则以"减少返工"为目标，**每条都可检查**，不写口号。

## 一、工作方式

1. **先读 docs 再动手**：确认需求属于哪个模块、术语与状态定义是否一致（"已完工"≠"已验收"）；文档没写的，先补文档再写代码。
2. **一次只做一件事**：一个提交只解决一个问题，不夹带"顺手重构"；出现连锁改动先说明，不自行扩大范围。
3. **修改前先列出要改的文件**：新增/修改/删除逐项列清"改什么、为什么"，改完对照清单复核，确认无遗漏、无夹带。
4. **终端命令由我执行并解释**：直接执行，并说明"做什么、为什么现在做、有什么副作用"；不可逆操作（删数据、重置历史、强推）**先报风险再等确认**。

## 二、技术栈（锁定，不得擅自更换或升级大版本）

**基线：Java 21 + Spring Boot 4.1.11 + Maven + MySQL 8 + Vue 3。**

| 层 | 技术 | 版本 |
|---|---|---|
| 语言 | Java | **21** |
| 框架 | Spring Boot | **4.1.11**（补丁可跟新，minor 不跨） |
| 构建 | Maven | ≥ 3.9 |
| 数据库 | MySQL | **8.x** |
| 持久层 | Spring Data JPA | 随 Boot |
| 迁移 | Flyway | 脚本只增不改，`ddl-auto=validate` |
| 安全 | Spring Security + JWT + BCrypt | 随 Boot |
| 校验 | Jakarta Validation（`jakarta.*`） | 随 Boot |
| 前端 | Vue 3 + Vite + Element Plus + Pinia + Vue Router + Axios | — |
| 测试 | JUnit 5 + MockMvc + JaCoCo | — |

> 更换任何一项需先在 `docs/02-架构.md` 记录理由，不得直接在 `pom.xml` / `package.json` 里改。

- 环境分 `dev / test / prod` 三套 Profile；生产必须显式 `SPRING_PROFILES_ACTIVE=prod`，**禁止默认配置直连生产库**。
- 表结构只由 Flyway 改；生产 `flyway.clean-disabled=true`，永不执行 `clean`。

## 三、后端分层规则

| 层 | 只做 | 禁止 |
|---|---|---|
| controller | 收参、调 Service、包 `ApiResponse` | 写业务判断、直接调 Repository |
| service | 业务规则、事务边界、越权校验、状态流转 | 拼 SQL、返回 Entity |
| repository | 数据存取（JPA 接口） | 写业务逻辑、返回 DTO |
| entity / dto | entity 对应表；dto 为接口契约 | Entity 出现在 Controller 签名、直接返回前端 |
| security / config | 认证授权、Bean 装配 | 执行业务逻辑 |

- 状态变更只能走语义化动作（`POST /repair-orders/{id}/assign`），**禁止"直接改状态字段"的接口**。
- 跨模块调用走 Service 接口，不直接调别人的 Repository。

## 四、接口约定

- 统一返回 `ApiResponse { code, message, data }`，**`code=0` 为成功**，其余按错误码表处理；新增码须同步 `ErrorCode` 与 `docs/02-架构.md`。
- 分页：`page` 默认 **1**（从 1 开始）、`pageSize` 默认 **20**、最大 **50**，响应含 `list/total/page/pageSize/totalPages`。
- 路径统一 `/api`，小写复数连字符（`/api/repair-orders`）；GET 查、POST 建、PUT 全改、DELETE 删。
- 时间用 ISO-8601 带时区；**金额用整数分**（`12500` = 125.00 元），禁用浮点。

## 五、安全红线（违反即打回）

- 密码只存 **BCrypt** 哈希，任何响应不得包含 `password` 字段。
- JWT 有效期 **2 小时**，载荷只放 `sub/role/iat/exp`，**不放手机号、身份证**。
- 每条查询/修改必须校验资源归属（越权防护），不能只靠前端隐藏。
- 入参一律 `@Valid`；异常统一由 `GlobalExceptionHandler` 翻译，生产环境**不返回堆栈、SQL、类名**。
- 数据库密码、`JWT_SECRET` 走**环境变量**，不写进 yml、不进仓库。
- 上传文件存本地并校验类型/大小，下载必须经鉴权接口，禁止暴露可遍历路径。

## 六、命名与提交规范

| 对象 | 用 | 不用 |
|---|---|---|
| 项目 / 根包 | PMS / `com.pms` | campusmarket、market |
| 报修工单 | `RepairOrder` | `Order`、`Item`、`Ticket` |
| 账单 / 费用项 | `Bill` / `FeeItem` | `Invoice`、`Charge` |
| 房屋 / 住户 | `House` / `Resident` | `Room`、`Property`、`Member` |
| 表名 / 列名 | `repair_orders` / `created_at` | 驼峰表名 |

提交格式：`<type>: <说明>`，type 仅限 `feat / fix / docs / chore / test / refactor / style / perf`；说明用中文、动词开头（如 `feat: 新增工单派单接口`）。

- 分支：`main` 稳定，功能走 `feature/xxx`，合并后删除。
- 提交前跑 `git status`，确认无 `.env`、`target/`、`node_modules/`、`uploads/` 混入。
- 打标签：课程节点用附注标签 `v0.x.0`，说明写清本课交付物。

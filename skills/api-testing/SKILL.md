---
name: api-testing
description: 为物业管理系统（PMS）的 Spring Boot 接口编写 JUnit 5 + MockMvc 自动化测试时使用。适用于新增/修改 Controller 后补测试、修复越权或参数校验缺陷后回归、以及每课收工前的自动验证。触发词：写接口测试、补 MockMvc 用例、验证权限、跑后端测试。
---

# 接口自动测试规范（api-testing）

> 原需求中的「校园集市」在本仓库对应**物业管理系统（PMS）**，实体同理替换：
> 商品 → 房屋/工单，订单 → 账单，学生 → 住户，管理员 → 物业员工，超管 → 系统管理员。

## 一、何时使用

满足任一条件就该加载本技能，并按本文件的规则产出测试：

1. 新增或修改了 `@RestController` 的接口（含只加了一个查询接口）；
2. 调整了 `SecurityConfig`、`@PreAuthorize`、`JwtAuthenticationFilter` 等安全相关代码；
3. 修复了参数校验、越权、状态流转类缺陷，需要防回归；
4. 每课收工前，需要给出"后端测试全绿"的证据。

**不适用**：纯前端改动、纯文档改动、只改日志级别这类无行为变化的修改。

## 二、用例分类（硬性要求）

每个接口**至少 4 类**用例；涉及状态字段变化的接口**必须再加第 5 类**。

| # | 类别 | 目的 | 断言重点 |
|---|---|---|---|
| 1 | **正常** | 证明主流程可用 | HTTP 200 + `code=0` + 关键业务字段/状态变化 |
| 2 | **参数错误** | 证明 `@Valid` 生效 | HTTP 400 + `code=40001` + `message` 指向具体字段 |
| 3 | **未登录** | 证明接口不被匿名访问 | HTTP 401 + `code=1002` |
| 4 | **无权限** | 证明 RBAC 生效 | HTTP 403 + `code=1003` |
| 5 | **状态不允许**（有状态变更时必加） | 证明状态机不被绕过 | HTTP 409 + `code=40901`（或业务约定的 42201） |

补充规则：

- **写接口**（POST/PUT/PATCH/DELETE）必须同时覆盖 3 和 4；读接口至少要覆盖 3 或 4 中的一种（取决于是否要求登录）。
- **数据级越权**（A 访问 B 的数据）单独成例，断言 `403 + 1003`，不能与"接口级无权限"合并。
- 一个用例只断言一个场景，**不要在一个 `@Test` 里塞三种失败情况**。

## 三、测试环境（隔离是底线）

| 规则 | 说明 |
|---|---|
| Profile | 测试类必须 `@ActiveProfiles("test")`，禁止用 `dev` |
| 数据库 | 固定连 `pms_test`；`application-test.yml` 里 URL 必须**硬编码库名**，不能写成 `${DB_NAME:pms_test}`（`.env` 的 `DB_NAME=pms` 会覆盖默认值，导致打到开发库） |
| 数据隔离 | `@SpringBootTest` 类上加 `@Transactional`，每个用例结束自动回滚 |
| 造数 | 需要的基础数据在 `@BeforeEach` 里插入，**必须能被回滚**；唯一键字段（手机号）用随机值，避免与种子数据冲突 |
| 禁止 | 不得依赖 `dev` 库的 `DataSeeder` 数据；不得在测试里 `TRUNCATE` / `DELETE` 全表 |
| 迁移 | 首次跑测试时 Flyway 会自动迁移 `pms_test`，属正常现象，不要手工建表 |

## 四、代码规范

```java
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class XxxControllerTest {

    @Autowired MockMvc mockMvc;

    @Test
    @DisplayName("创建工单：正常返回 code=0 且状态为待受理")
    void createOrder_ok() throws Exception {
        mockMvc.perform(post("/api/repair-orders")
                        .header("Authorization", "Bearer " + tokenOf(...))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"houseId":1,"category":"WATER","description":"漏水"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.status").value("PENDING"));
    }
}
```

硬性约定：

1. **方法名**：`操作_场景`，如 `createOrder_ok`、`createOrder_invalidCategory`、`createOrder_anonymous`、`createOrder_noPermission`。
2. **`@DisplayName` 用中文**，写清"谁、做什么、期望什么"。
3. **双断言**：既要 HTTP 状态码，也要 `$.code` 业务码，缺一不可。
4. **令牌**：优先用 `JwtTokenProvider` 直接签发（聚焦权限判断），需要验证登录链路时才走 `/api/auth/login`。
5. **不 mock 被测逻辑**：Service 的真实实现要跑；只 mock 外部依赖（支付渠道、短信）。
6. **不写"实现细节"断言**：断言响应与数据库状态，不断言"调了几次私有方法"。

## 五、已知坑（照做可省 1 小时）

| 现象 | 原因 | 处理 |
|---|---|---|
| `@WebMvcTest` 启动失败，提示缺 `JwtTokenProvider` | `JwtAuthenticationFilter` 是 Filter 组件，切片会加载它 | 用 `@MockitoBean` 补它的依赖；或直接改用 `@SpringBootTest` |
| `/me` 返回 200 但 `data` 为 null | `@WebMvcTest(addFilters=false)` 下 `@AuthenticationPrincipal` 解析器不生效，注入了字段全 null 的对象 | `/me` 这类依赖 `SecurityContext` 的接口用 `@SpringBootTest` + 真实过滤链测 |
| 测试打到了开发库 | `.env` 的 `DB_NAME` 覆盖了 yml 默认值 | test profile 的 URL 硬编码 `pms_test` |
| 第二次跑测试唯一键冲突 | 造数没回滚，或用了固定手机号 | 加 `@Transactional`，唯一字段用随机值 |
| 权限用例全失败（都 403） | 测试库没有 `role_permissions` 数据 | `@BeforeEach` 里按需插入权限映射，随事务回滚 |

## 六、输出格式（必须按此顺序）

### 第 1 步：先给用例清单表格

| # | 用例 | 请求 | 期望 HTTP | 期望 code | 说明 |
|---|---|---|---|---|---|
| 1 | 正常创建 | POST /api/repair-orders | 200 | 0 | 校验返回状态为 PENDING |
| 2 | 分类非法 | 同上，category=FOO | 400 | 40001 | 校验 message 含 category |
| 3 | 未登录 | 无 Authorization | 401 | 1002 | — |
| 4 | 无权限 | 住户调用客服接口 | 403 | 1003 | — |
| 5 | 状态不允许 | 对已关闭工单派单 | 409 | 40901 | 状态表 §4.1 |

### 第 2 步：再写测试代码

按上表顺序实现，类名 `<被测类>Test`，放在与被测类相同的包下。

### 第 3 步：直接运行并汇报

由我执行（不要只给命令），汇报时给出：

- `Tests run / Failures / Errors / Skipped` 汇总；
- 逐条用例的通过状态；
- 若失败：贴出失败断言与被测响应，说明是**实现错**还是**用例写错**。

## 七、提交前检查清单

- [ ] 每个接口 ≥ 4 类用例，有状态变更的 ≥ 5 类
- [ ] 每条用例都同时断言 HTTP 状态与 `$.code`
- [ ] 全部用例 `@ActiveProfiles("test")` + `@Transactional`
- [ ] 没有依赖 `dev` 库数据、没有固定手机号
- [ ] 跑完 `mvn test` 全绿，且开发库 `pms` 行数未变化
- [ ] 用例清单与实现一一对应，无遗漏、无多余

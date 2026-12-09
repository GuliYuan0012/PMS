---
name: api-development
description: 在物业管理系统（PMS）Spring Boot 后端新增或修改接口时使用。当用户要求「实现某个接口」「新增接口」「修改接口」时调用。触发词：加接口、改接口、实现 API、补 Controller。
---

# 接口开发流程

> 原需求中的「校园集市」在本仓库对应**物业管理系统（PMS）**：商品→房屋/工单，订单→账单，学生→住户。
> 接口定义以 `docs/05-接口清单.md` 为准，权限以 `docs/04-权限.md` 为准。

## 开始前（必须先读）

1. `RULES.md` —— 分层规则、命名、提交规范
2. `docs/05-接口清单.md` 中该接口的定义（方法、路径、谁能调用、状态变化）
3. `docs/04-权限.md` 中该接口需要的权限点与数据权限规则
4. 涉及状态变化时，读 `docs/01-需求.md` §4 的状态流转表（工单 23 条、账单 15 条）
5. 涉及数据读写时，读 `docs/03-数据库.md` 对应表结构与索引

## 实现顺序

| 步骤 | 内容 | 注意 |
|---|---|---|
| 1 | **entity / dto** | 实体映射表字段；请求/响应用 `record` DTO，带 Jakarta Validation 注解（`@NotBlank`、`@Pattern`、`@Size`） |
| 2 | **repository** | 继承 `JpaRepository`，用方法名派生查询或 `@Query`（JPQL），**严禁字符串拼接 SQL** |
| 3 | **service** | 业务规则 + 状态流转 + **数据权限校验**（`OwnershipChecker`）；多步写入加 `@Transactional(rollbackFor = Exception.class)` |
| 4 | **controller** | 挂 `@PreAuthorize("hasAuthority('模块:动作')")` 与 `@Valid`，调 service，返回 `ApiResponse.ok(...)` |
| 5 | **同步文档** | 接口定义有变化时更新 `docs/05-接口清单.md`；新增权限点则同步 `docs/04-权限.md` 与 `V{n}__permissions.sql` |

## 状态变更的硬性做法

本系统的状态机**没有配置表**，状态与动作定义在 `docs/01-需求.md` §4，由 Service 的方法承载：

```java
// 正确：动作方法内部校验"当前状态是否允许"
public void assign(Long orderId, Long workerId) {
    RepairOrder order = load(orderId);
    if (!"PENDING".equals(order.getStatus())) {
        throw new BizException(ErrorCode.STATE_CONFLICT, "仅待受理工单可派单");
    }
    order.setStatus("ASSIGNED");
    ...
}
```

- 每个状态动作对应一个 Service 方法，方法名与状态表"动作"列一致（`assign` / `accept` / `complete` / `acceptance`…）
- 状态变更必须同时写 `repair_order_log`（谁、何时、从什么状态到什么状态）
- 新增状态或动作前，先改 `docs/01-需求.md` 的状态表，再改代码

## 禁止

- ❌ 在 controller 里写业务判断（只收参、调 service、包 `ApiResponse`）
- ❌ 拼接原生 SQL 字符串
- ❌ 直接返回含 `password` 字段的 Entity（必须转 DTO）
- ❌ 绕过状态校验直接 `setStatus()`（如"派单接口里顺手把状态改成 COMPLETED"）
- ❌ 跳过数据权限校验（有接口权限 ≠ 有权操作这条数据）
- ❌ 在 Service 里调用别人的 Repository（跨模块走 Service 接口）

## 完成后必须输出

1. **改动了哪些文件** —— 新增/修改/删除逐项列出，每条一句话说明改了什么
2. **运行对应 MockMvc 测试并汇报** —— 按 `skills/api-testing/SKILL.md` 的 5 类用例覆盖，直接执行 `mvn test` 并给出 `Tests run` 汇总与逐条结果
3. **可能的风险和未覆盖的边界情况** —— 至少回答：并发下会不会重复写入？失败回滚是否完整？哪些 P1/P2 场景本次没做？

## 自检清单

- [ ] Controller 方法体不超过 3 行（收参 → 调 service → 返回）
- [ ] 写接口都有 `@PreAuthorize`，且权限点能在 `permissions` 表里查到
- [ ] 多步写操作有 `@Transactional(rollbackFor = Exception.class)`
- [ ] 涉及他人数据时调用了 `OwnershipChecker`
- [ ] 状态变更写了流转日志
- [ ] 响应 DTO 不含密码、不含内部字段
- [ ] `docs/05-接口清单.md` 与实际路径/方法一致

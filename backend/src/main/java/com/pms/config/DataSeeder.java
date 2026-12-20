package com.pms.config;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 开发环境种子数据。
 *
 * <p>只在 {@code dev} Profile 下执行，**生产环境不会运行**。
 *
 * <p>幂等策略：启动时先查 {@code sys_user} 是否已有数据，有则整体跳过，
 * 因此重复启动不会产生主键或唯一键冲突。
 *
 * <p>数据映射（依据 docs/03-数据库.md §0）：
 * <ul>
 *   <li>角色 → {@code sys_user.user_type}：RESIDENT / STAFF / ADMIN</li>
 *   <li>商品分类 → {@code fee_item}（费用项）</li>
 *   <li>商品 → {@code repair_order}（报修工单），覆盖全部 11 种状态</li>
 *   <li>订单 → {@code bill}（账单），覆盖 5 种核心状态</li>
 * </ul>
 *
 * <p>所有姓名、手机号均为虚构测试数据，不对应真实人员。
 */
@Component
@Profile("dev")
public class DataSeeder implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DataSeeder.class);

    /** 统一测试密码（仅开发环境）。 */
    private static final String RAW_PASSWORD = "Test@1234";

    private static final String[] REPAIR_STATUSES = {
            "PENDING", "ASSIGNED", "ACCEPTED", "IN_PROGRESS", "WAITING_PARTS", "NO_ACCESS",
            "PENDING_ACCEPT", "COMPLETED", "CLOSED", "CANCELED", "MERGED"
    };

    private static final String[] REPAIR_CATEGORIES = {
            "WATER", "ELECTRIC", "ELEVATOR", "DOOR", "PUBLIC", "OTHER"
    };

    private final JdbcTemplate jdbc;
    private final PasswordEncoder passwordEncoder;

    public DataSeeder(JdbcTemplate jdbc, PasswordEncoder passwordEncoder) {
        this.jdbc = jdbc;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    @Transactional
    public void run(String... args) {
        // 权限数据独立初始化：即使业务数据早已存在，V2 新增的权限表也要补齐
        seedPermissions();
        seedRolePermissions();
        seedSellerProfiles();

        Integer existing = jdbc.queryForObject("SELECT COUNT(*) FROM sys_user", Integer.class);
        if (existing != null && existing > 0) {
            log.info("[种子数据] 业务数据已初始化过（sys_user={} 条），跳过", existing);
            return;
        }

        String hash = passwordEncoder.encode(RAW_PASSWORD);
        seedFeeItems();
        seedHouses();
        seedUsers(hash);
        seedResidents();
        seedRepairOrders();
        seedBills();

        log.info("[种子数据] 初始化完成：fee_item=10, house=12, sys_user=22, resident=18, repair_order=50, bill=12");
        log.info("[种子数据] 测试账号：住户 13900000001~13900000020 / 管理员 13900000101 / 超管 13900000102，密码统一 {}", RAW_PASSWORD);
    }

    /** 10 个费用项（对应"10 个商品分类"）。 */
    private void seedFeeItems() {
        String[][] items = {
                {"物业费", "AREA", "250"},
                {"电梯运行费", "AREA", "80"},
                {"公共能耗公摊", "AREA", "60"},
                {"水费", "FIXED", "4500"},
                {"电费", "FIXED", "8000"},
                {"停车费", "FIXED", "15000"},
                {"垃圾处理费", "FIXED", "1200"},
                {"门禁卡工本费", "FIXED", "2000"},
                {"装修管理费", "FIXED", "50000"},
                {"公共维修基金", "FIXED", "10000"}
        };
        // 幂等且兼容迁移预置：V24/V26/V27 会先插入租金/装修押金/账户充值，不能假设 id 1~10 为空
        for (String[] item : items) {
            Integer exists = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM fee_item WHERE name = ?", Integer.class, item[0]);
            if (exists == null || exists == 0) {
                jdbc.update("INSERT INTO fee_item (name, charge_type, unit_price_fen, enabled) VALUES (?, ?, ?, 1)",
                        item[0], item[1], Long.parseLong(item[2]));
            }
        }
    }

    /** 12 套房屋（2 栋 × 6 套），并建立 小区→楼栋→单元→房间 层级（V13/V14 在干净库上早于种子执行）。 */
    private void seedHouses() {
        for (long b = 1; b <= 2; b++) {
            jdbc.update("INSERT INTO building (id, project_id, name, floor_count, unit_count) VALUES (?, 1, ?, 6, 1)",
                    b, String.valueOf(b));
            jdbc.update("INSERT INTO unit (id, building_id, name) VALUES (?, ?, '1')", b, b);
        }
        String[] rooms = {"101", "102", "103", "201", "202", "203"};
        long id = 1;
        for (long building = 1; building <= 2; building++) {
            for (String room : rooms) {
                jdbc.update("INSERT INTO house (id, project_id, unit_id, building_no, unit_no, room_no, area, status) "
                                + "VALUES (?, 1, ?, ?, '1', ?, ?, 'NORMAL')",
                        id, building, String.valueOf(building), room,
                        new BigDecimal("89.50").add(BigDecimal.valueOf(id)));
                id++;
            }
        }
    }

    /** 22 个账号：20 住户 + 1 物业管理员 + 1 系统超管。 */
    private void seedUsers(String hash) {
        for (int i = 1; i <= 20; i++) {
            String phone = String.format("139%08d", i);
            jdbc.update("INSERT INTO sys_user (id, phone, password, real_name, user_type, status) VALUES (?, ?, ?, ?, ?, ?)",
                    (long) i, phone, hash, "测试住户" + String.format("%02d", i), "RESIDENT", "ACTIVE");
        }
        jdbc.update("INSERT INTO sys_user (id, phone, password, real_name, user_type, staff_role, status) VALUES (?, ?, ?, ?, ?, ?, ?)",
                21L, "13900000101", hash, "测试管理员", "STAFF", "MANAGER", "ACTIVE");
        jdbc.update("INSERT INTO sys_user (id, phone, password, real_name, user_type, status) VALUES (?, ?, ?, ?, ?, ?)",
                22L, "13900000102", hash, "测试超管", "ADMIN", "ACTIVE");
    }

    /** 住户关系：12 个业主（一房一人）+ 6 个租户。 */
    private void seedResidents() {
        long id = 1;
        for (long houseId = 1; houseId <= 12; houseId++) {
            jdbc.update("INSERT INTO resident (id, house_id, user_id, role, status, start_date) VALUES (?, ?, ?, ?, ?, ?)",
                    id++, houseId, houseId, "OWNER", "ACTIVE", LocalDate.of(2025, 1, 1));
        }
        for (long tenant = 13; tenant <= 18; tenant++) {
            jdbc.update("INSERT INTO resident (id, house_id, user_id, role, status, start_date) VALUES (?, ?, ?, ?, ?, ?)",
                    id++, tenant - 12, tenant, "TENANT", "ACTIVE", LocalDate.of(2026, 1, 1));
        }
    }

    /** 50 张工单，覆盖全部 11 种状态。 */
    private void seedRepairOrders() {
        for (int i = 0; i < 50; i++) {
            String status = REPAIR_STATUSES[i % REPAIR_STATUSES.length];
            String category = REPAIR_CATEGORIES[i % REPAIR_CATEGORIES.length];
            long houseId = (i % 12) + 1L;
            long creatorId = (i % 20) + 1L;
            boolean assigned = !List.of("PENDING", "CLOSED", "CANCELED", "MERGED").contains(status);
            Long assigneeId = assigned ? 21L : null;
            String urgency = (i % 7 == 0) ? "EMERGENCY" : "NORMAL";
            String source = (i % 9 == 0) ? "STAFF" : "RESIDENT";

            jdbc.update("INSERT INTO repair_order (id, house_id, creator_id, category, description, urgency, source, status, assignee_id, created_at) "
                            + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                    (long) (i + 1), houseId, creatorId, category,
                    "测试工单-" + (i + 1) + "：管道渗水，请尽快上门处理",
                    urgency, source, status, assigneeId,
                    LocalDateTime.now().minusDays(i));
        }
    }

    /** 12 张账单，覆盖 DRAFT / PENDING / PARTIAL / PAID / OVERDUE 五种状态。 */
    private void seedBills() {
        String[] statuses = {"DRAFT", "PENDING", "PARTIAL", "PAID", "OVERDUE"};
        String[] feeNames = {"物业费", "电梯运行费", "公共能耗公摊", "水费", "电费",
                "停车费", "垃圾处理费", "门禁卡工本费", "装修管理费", "公共维修基金"};
        for (int i = 1; i <= 12; i++) {
            String status = statuses[(i - 1) % statuses.length];
            long houseId = i;
            long feeItemId = jdbc.queryForObject(
                    "SELECT id FROM fee_item WHERE name = ? ORDER BY id LIMIT 1",
                    Long.class, feeNames[(i - 1) % feeNames.length]);
            long amount = 25_000L + (long) i * 1_000;
            long paid = switch (status) {
                case "PARTIAL" -> amount / 2;
                case "PAID" -> amount;
                default -> 0L;
            };
            jdbc.update("INSERT INTO bill (id, house_id, fee_item_id, `period`, amount_fen, paid_fen, "
                            + "snapshot_area, snapshot_price_fen, due_date, status) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                    (long) i, houseId, feeItemId, "2026-11", amount, paid,
                    new BigDecimal("100.00"), 250L, LocalDate.of(2026, 11, 30), status);

            if ("PAID".equals(status)) {
                jdbc.update("INSERT INTO payment (id, bill_id, payer_id, channel, trade_no, amount_fen, status, paid_at) "
                                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                        (long) i, (long) i, houseId, "CASH", "SEED-PAY-" + i, amount, "SUCCESS",
                        LocalDateTime.now().minusDays(5));
            }
        }
    }
    /** 42 个权限点（与 docs/04-权限.md §一 完全一致）。 */
    private void seedPermissions() {
        // 不能"有数据就跳过"：迁移脚本（如 V4）可能已插入部分权限点，
        // 那样会导致其余权限点永远补不齐。这里改为逐条 INSERT IGNORE，天然幂等。
        String[][] rows = {
                {"auth:login", "auth", "login", "用手机号+密码或验证码换取令牌"},
                {"auth:me", "auth", "me", "读取当前登录人的基本信息与角色"},
                {"house:read", "house", "read", "查看本人作为业主/租户/成员的房屋"},
                {"house:bind", "house", "bind", "提交产权认证并绑定到某套房屋"},
                {"house:manage", "house", "manage", "维护楼栋、单元、房屋基础档案"},
                {"resident:read", "resident", "read", "查看某套房屋的业主/租户/成员名单"},
                {"resident:manage", "resident", "manage", "邀请租户、移除家庭成员、登记退租"},
                {"bill:read", "bill", "read", "查看本人名下房屋的账单与欠费"},
                {"bill:pay", "bill", "pay", "对本人账单发起在线支付"},
                {"bill:receipt", "bill", "receipt", "下载本人支付流水对应的电子收据"},
                {"bill:read_all", "bill", "read_all", "查看全小区账单（财务视角）"},
                {"bill:generate", "bill", "generate", "按账期批量生成账单草稿"},
                {"bill:publish", "bill", "publish", "把草稿账单发布为待缴"},
                {"bill:void", "bill", "void", "作废尚未产生支付的账单"},
                {"bill:collect", "bill", "collect", "核销现金/转账等线下收款"},
                {"fee:read", "fee", "read", "查看费用项与费率配置"},
                {"fee:manage", "fee", "manage", "新增/修改费用项与费率"},
                {"order:submit", "order", "submit", "以住户身份提交报修（含紧急上报）"},
                {"order:read", "order", "read", "查看本人有权房屋的工单及流转记录"},
                {"order:cancel", "order", "cancel", "撤销本人提交且尚未开工的工单"},
                {"order:accept", "order", "accept", "对本人房屋的待验收工单做验收"},
                {"order:pool", "order", "pool", "查看全小区工单池并按紧急度排序"},
                {"order:create_offline", "order", "create_offline", "客服代不会用手机的住户录入工单"},
                {"order:assign", "order", "assign", "派单、撤回派单、转派给维修工"},
                {"order:merge", "order", "merge", "把重复工单并入主单"},
                {"order:invalidate", "order", "invalidate", "把误报/越权工单判为无效并关闭"},
                {"order:log", "order", "log", "查看任意工单的完整流转记录"},
                {"order:task_read", "order", "task_read", "维修工查看派给自己的任务列表"},
                {"order:work", "order", "work", "维修工接单、到场、挂起、完工等操作"},
                {"visitor:verify", "visitor", "verify", "扫描访客二维码并核验放行"},
                {"visitor:register", "visitor", "register", "手工登记无预约访客"},
                {"visitor:read", "visitor", "read", "查看访客进出记录"},
                {"incident:create", "incident", "create", "上报门口/公共区域异常事件"},
                {"notice:read", "notice", "read", "查看与自己房屋相关的公告"},
                {"notice:publish", "notice", "publish", "发布/撤回公告并指定楼栋范围"},
                {"report:export", "report", "export", "导出月度收缴报表"},
                {"dashboard:read", "dashboard", "read", "查看收缴率与欠费 TOP 看板"},
                {"user:read", "user", "read", "查看员工账号列表"},
                {"user:create", "user", "create", "创建员工账号并分配岗位"},
                {"user:disable", "user", "disable", "启用/禁用员工账号"},
                {"system:dict", "system", "dict", "维护费用类型等数据字典"},
                {"system:audit", "system", "audit", "查询敏感操作审计日志"}
        };
        for (String[] r : rows) {
            jdbc.update("INSERT IGNORE INTO permissions (code, module, action, description) VALUES (?, ?, ?, ?)",
                    r[0], r[1], r[2], r[3]);
        }
        log.info("[种子数据] 写入权限点 {} 条", rows.length);
    }

    /** 4 个基础角色的权限映射（与 docs/04-权限.md §二 完全一致，共 49 条）。 */
    private void seedRolePermissions() {
        // 同上：逐条 INSERT IGNORE，避免被迁移脚本插入的部分数据"堵死"
        Map<String, List<String>> mapping = new LinkedHashMap<>();
        mapping.put("GUEST", List.of("auth:login"));
        mapping.put("RESIDENT", List.of(
                "auth:login", "auth:me", "house:read", "house:bind",
                "resident:read", "resident:manage",
                "bill:read", "bill:pay", "bill:receipt",
                "order:submit", "order:read", "order:cancel", "order:accept",
                "notice:read"));
        mapping.put("STAFF", List.of(
                "auth:login", "auth:me",
                "bill:read_all", "bill:generate", "bill:publish", "bill:void", "bill:collect",
                "fee:read", "fee:manage",
                "order:pool", "order:create_offline", "order:assign", "order:merge",
                "order:invalidate", "order:log", "order:task_read", "order:work",
                "visitor:verify", "visitor:register", "visitor:read", "incident:create",
                "notice:read", "notice:publish",
                "report:export", "dashboard:read"));
        mapping.put("ADMIN", List.of(
                "auth:login", "auth:me", "house:manage", "fee:read",
                "user:read", "user:create", "user:disable",
                "system:dict", "system:audit"));

        int total = 0;
        for (Map.Entry<String, List<String>> e : mapping.entrySet()) {
            for (String code : e.getValue()) {
                jdbc.update("INSERT IGNORE INTO role_permissions (role, permission_code) VALUES (?, ?)", e.getKey(), code);
                total++;
            }
        }
        log.info("[种子数据] 写入角色权限映射 {} 条（GUEST/RESIDENT/STAFF/ADMIN）", total);
    }

    /**
     * 卖家认证信息（幂等）：为物业员工补一条 seller_profiles。
     * 用 INSERT IGNORE + uk_seller_profile_user 保证重复启动不报错、不覆盖已有认证结果。
     */
    private void seedSellerProfiles() {
        int inserted = jdbc.update("""
                INSERT IGNORE INTO seller_profiles (user_id, student_verified, contact_verified)
                SELECT id, 1, 1 FROM sys_user WHERE user_type = 'STAFF'
                """);
        if (inserted > 0) {
            log.info("[种子数据] 补充卖家认证信息 {} 条", inserted);
        }
    }
}
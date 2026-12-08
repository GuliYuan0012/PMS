package com.pms.config;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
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
        Integer existing = jdbc.queryForObject("SELECT COUNT(*) FROM sys_user", Integer.class);
        if (existing != null && existing > 0) {
            log.info("[种子数据] 已初始化过（sys_user={} 条），跳过", existing);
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
        for (int i = 0; i < items.length; i++) {
            jdbc.update("INSERT INTO fee_item (id, name, charge_type, unit_price_fen) VALUES (?, ?, ?, ?)",
                    i + 1L, items[i][0], items[i][1], Long.parseLong(items[i][2]));
        }
    }

    /** 12 套房屋（2 栋 × 6 套）。 */
    private void seedHouses() {
        String[] rooms = {"101", "102", "103", "201", "202", "203"};
        long id = 1;
        for (String building : new String[]{"1", "2"}) {
            for (String room : rooms) {
                jdbc.update("INSERT INTO house (id, building_no, unit_no, room_no, area, status) VALUES (?, ?, ?, ?, ?, ?)",
                        id, building, "1", room, new BigDecimal("89.50").add(BigDecimal.valueOf(id)), "NORMAL");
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
        for (int i = 1; i <= 12; i++) {
            String status = statuses[(i - 1) % statuses.length];
            long houseId = i;
            long feeItemId = ((i - 1) % 10) + 1L;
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
}

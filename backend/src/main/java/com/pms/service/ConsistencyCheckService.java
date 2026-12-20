package com.pms.service;

import com.pms.dto.response.ConsistencyCheckResponse;
import com.pms.dto.response.ConsistencyCheckResponse.CheckResult;
import com.pms.dto.response.ConsistencyCheckResponse.Issue;
import com.pms.dto.response.MyScoreResponse;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 只读数据一致性校验：8 项跨表巡检，只读取、不写任何业务数据。
 *
 * <p>检查项：
 * <ol>
 *   <li>bill vs payment</li>
 *   <li>工单状态 vs 工单日志</li>
 *   <li>评分 vs 评价（seller_scores / repair_review）</li>
 *   <li>房屋 vs 住户 vs 合同</li>
 *   <li>车位 vs 车辆</li>
 *   <li>余额 vs 流水</li>
 *   <li>巡检异常 vs 工单</li>
 *   <li>软删小区下是否有有效楼栋</li>
 * </ol>
 */
@Service
public class ConsistencyCheckService {

    private static final String BILL = "账单 vs 支付流水";
    private static final String ORDER_LOG = "工单状态 vs 工单日志";
    private static final String REVIEW_SCORE = "评分 vs 评价";
    private static final String HOUSE = "房屋 vs 住户 vs 合同";
    private static final String PARKING = "车位 vs 车辆";
    private static final String BALANCE = "余额 vs 流水";
    private static final String INSPECTION = "巡检异常 vs 工单";
    private static final String PROJECT = "软删小区 vs 有效楼栋";

    private final JdbcTemplate jdbc;
    private final SellerScoreService sellerScoreService;

    public ConsistencyCheckService(JdbcTemplate jdbc, SellerScoreService sellerScoreService) {
        this.jdbc = jdbc;
        this.sellerScoreService = sellerScoreService;
    }

    @Transactional(readOnly = true)
    public ConsistencyCheckResponse run() {
        List<CheckResult> checks = new ArrayList<>();
        checks.add(result("bill_payment", BILL,
                "账单已缴金额与成功支付流水合计、账单状态是否一致",
                checkBillPayment()));
        checks.add(result("order_log", ORDER_LOG,
                "工单当前状态与最后一条工单日志状态、是否存在缺失日志",
                checkOrderLog()));
        checks.add(result("review_score", REVIEW_SCORE,
                "seller_scores 与实时评价计算、评价记录与工单维修工是否一致",
                checkReviewScore()));
        checks.add(result("house_resident_contract", HOUSE,
                "房屋占用状态与有效住户、合同与房屋/承租人/小区是否一致",
                checkHouseResidentContract()));
        checks.add(result("parking_vehicle", PARKING,
                "车辆车位/房屋归属与停车位、房屋所属小区是否一致",
                checkParkingVehicle()));
        checks.add(result("account_balance_flow", BALANCE,
                "账户余额与余额流水净额、最后流水余额是否一致",
                checkAccountBalanceFlow()));
        checks.add(result("inspection_repair_order", INSPECTION,
                "异常巡检是否生成工单、关联工单是否存在、正常巡检是否误挂工单",
                checkInspectionRepairOrder()));
        checks.add(result("soft_deleted_project_buildings", PROJECT,
                "已软删小区下是否仍存在有效楼栋",
                checkSoftDeletedProjectBuildings()));

        List<Issue> all = new ArrayList<>();
        for (CheckResult c : checks) {
            all.addAll(c.issues());
        }
        int passed = (int) checks.stream().filter(CheckResult::passed).count();
        return new ConsistencyCheckResponse(
                LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME),
                checks.size(), passed, checks.size() - passed, all.size(), checks, all);
    }

    private CheckResult result(String key, String name, String description, List<Issue> issues) {
        return new CheckResult(key, name, description, issues.isEmpty(), issues.size(), issues);
    }

    private Issue issue(String key, String name, String type, String message, Long bizId,
                        Map<String, Object> details) {
        return new Issue(key, name, type, message, bizId, details == null ? Map.of() : details);
    }

    private long num(Object value) {
        if (value == null) {
            return 0L;
        }
        if (value instanceof Boolean b) {
            return b ? 1L : 0L;
        }
        return ((Number) value).longValue();
    }

    private double dbl(Object value) {
        if (value == null) {
            return 0d;
        }
        if (value instanceof Boolean b) {
            return b ? 1d : 0d;
        }
        return ((Number) value).doubleValue();
    }

    private String text(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    private Map<String, Object> map(Object... kv) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            out.put(String.valueOf(kv[i]), kv[i + 1]);
        }
        return out;
    }

    // ---------------- 1. 账单 vs 支付流水 ----------------

    private List<Issue> checkBillPayment() {
        List<Issue> issues = new ArrayList<>();
        List<Map<String, Object>> mismatches = jdbc.queryForList("""
                SELECT b.id, b.house_id, b.period, b.amount_fen, b.paid_fen, b.status,
                       COALESCE(SUM(CASE WHEN p.status IN ('SUCCESS','COMPLETED') THEN p.amount_fen ELSE 0 END), 0) AS payment_sum
                  FROM bill b
                  LEFT JOIN payment p ON p.bill_id = b.id
                 WHERE b.status <> 'VOID'
                 GROUP BY b.id, b.house_id, b.period, b.amount_fen, b.paid_fen, b.status
                HAVING b.paid_fen <> payment_sum
                 ORDER BY b.id
                """);
        for (Map<String, Object> r : mismatches) {
            long id = num(r.get("id"));
            issues.add(issue("bill_payment", BILL, "PAID_AMOUNT_MISMATCH",
                    "账单 #" + id + " 已缴 " + num(r.get("paid_fen")) + " 分，但成功支付流水合计 "
                            + num(r.get("payment_sum")) + " 分",
                    id, map("billId", id, "houseId", r.get("house_id"), "period", r.get("period"),
                            "amountFen", r.get("amount_fen"), "paidFen", r.get("paid_fen"),
                            "status", r.get("status"), "paymentSumFen", r.get("payment_sum"))));
        }
        List<Map<String, Object>> statusRows = jdbc.queryForList("""
                SELECT id, house_id, period, amount_fen, paid_fen, status
                  FROM bill
                 WHERE status NOT IN ('VOID', 'DRAFT')
                   AND ((paid_fen >= amount_fen AND paid_fen > 0 AND status <> 'PAID')
                     OR (paid_fen > 0 AND paid_fen < amount_fen AND status <> 'PARTIAL')
                     OR (paid_fen = 0 AND status IN ('PAID', 'PARTIAL'))
                     OR paid_fen > amount_fen)
                 ORDER BY id
                """);
        for (Map<String, Object> r : statusRows) {
            long id = num(r.get("id"));
            issues.add(issue("bill_payment", BILL, "BILL_STATUS_MISMATCH",
                    "账单 #" + id + " 状态 " + r.get("status") + " 与金额不一致（应收 "
                            + num(r.get("amount_fen")) + " 分，已缴 " + num(r.get("paid_fen")) + " 分）",
                    id, map("billId", id, "houseId", r.get("house_id"), "period", r.get("period"),
                            "amountFen", r.get("amount_fen"), "paidFen", r.get("paid_fen"),
                            "status", r.get("status"))));
        }
        List<Map<String, Object>> orphans = jdbc.queryForList("""
                SELECT p.id, p.bill_id, p.amount_fen, p.status
                  FROM payment p LEFT JOIN bill b ON b.id = p.bill_id
                 WHERE p.bill_id IS NOT NULL AND b.id IS NULL
                 ORDER BY p.id
                """);
        for (Map<String, Object> r : orphans) {
            long id = num(r.get("id"));
            issues.add(issue("bill_payment", BILL, "ORPHAN_PAYMENT",
                    "支付 #" + id + " 指向不存在的账单 #" + num(r.get("bill_id")),
                    id, map("paymentId", id, "billId", r.get("bill_id"),
                            "amountFen", r.get("amount_fen"), "status", r.get("status"))));
        }
        return issues;
    }

    // ---------------- 2. 工单状态 vs 工单日志 ----------------

    private List<Issue> checkOrderLog() {
        List<Issue> issues = new ArrayList<>();
        List<Map<String, Object>> latest = jdbc.queryForList("""
                SELECT o.id, o.house_id, o.status, o.assignee_id,
                       l.id AS log_id, l.to_status, l.action, l.created_at
                  FROM repair_order o
                  JOIN repair_order_log l ON l.id = (
                        SELECT MAX(l2.id) FROM repair_order_log l2 WHERE l2.order_id = o.id
                  )
                 WHERE l.to_status <> o.status
                 ORDER BY o.id
                """);
        for (Map<String, Object> r : latest) {
            long id = num(r.get("id"));
            issues.add(issue("order_log", ORDER_LOG, "STATUS_MISMATCH",
                    "工单 #" + id + " 当前状态 " + r.get("status") + "，但最后一条日志（#"
                            + num(r.get("log_id")) + " " + r.get("action") + "）状态为 " + r.get("to_status"),
                    id, map("orderId", id, "status", r.get("status"), "logId", r.get("log_id"),
                            "logAction", r.get("action"), "logToStatus", r.get("to_status"),
                            "assigneeId", r.get("assignee_id"))));
        }
        List<Map<String, Object>> missing = jdbc.queryForList("""
                SELECT o.id, o.house_id, o.status, o.assignee_id
                  FROM repair_order o
                 WHERE o.status <> 'PENDING'
                   AND NOT EXISTS (SELECT 1 FROM repair_order_log l WHERE l.order_id = o.id)
                 ORDER BY o.id
                """);
        for (Map<String, Object> r : missing) {
            long id = num(r.get("id"));
            issues.add(issue("order_log", ORDER_LOG, "MISSING_LOG",
                    "工单 #" + id + " 当前状态为 " + r.get("status") + "，但没有任何工单状态日志",
                    id, map("orderId", id, "status", r.get("status"),
                            "assigneeId", r.get("assignee_id"))));
        }
        List<Map<String, Object>> orphanLogs = jdbc.queryForList("""
                SELECT l.id, l.order_id, l.action, l.to_status
                  FROM repair_order_log l LEFT JOIN repair_order o ON o.id = l.order_id
                 WHERE o.id IS NULL ORDER BY l.id
                """);
        for (Map<String, Object> r : orphanLogs) {
            long id = num(r.get("id"));
            issues.add(issue("order_log", ORDER_LOG, "ORPHAN_LOG",
                    "工单日志 #" + id + " 指向不存在的工单 #" + num(r.get("order_id")),
                    id, map("logId", id, "orderId", r.get("order_id"),
                            "action", r.get("action"), "toStatus", r.get("to_status"))));
        }
        return issues;
    }

    // ---------------- 3. 评分 vs 评价 ----------------

    private List<Issue> checkReviewScore() {
        List<Issue> issues = new ArrayList<>();
        // 有评价但缺少 seller_scores
        List<Map<String, Object>> missing = jdbc.queryForList("""
                SELECT r.worker_id, COUNT(*) AS review_count
                  FROM repair_review r
                  LEFT JOIN seller_scores s ON s.user_id = r.worker_id
                 WHERE s.user_id IS NULL
                 GROUP BY r.worker_id ORDER BY r.worker_id
                """);
        for (Map<String, Object> r : missing) {
            long workerId = num(r.get("worker_id"));
            issues.add(issue("review_score", REVIEW_SCORE, "MISSING_SELLER_SCORE",
                    "维修工 #" + workerId + " 有 " + num(r.get("review_count")) + " 条评价，但缺少 seller_scores 记录",
                    workerId, map("workerId", workerId, "reviewCount", r.get("review_count"))));
        }
        // seller_scores 与实时五维/评分重算对比（只读调用 myScore，不写库）
        List<Map<String, Object>> scores = jdbc.queryForList("""
                SELECT user_id, score, level, detail_json, frozen
                  FROM seller_scores ORDER BY user_id
                """);
        for (Map<String, Object> row : scores) {
            long userId = num(row.get("user_id"));
            if (num(row.get("frozen")) != 0) {
                continue;
            }
            MyScoreResponse live;
            try {
                live = sellerScoreService.myScore(userId);
            } catch (Exception e) {
                issues.add(issue("review_score", REVIEW_SCORE, "SCORE_RECHECK_FAILED",
                        "维修工 #" + userId + " 评分重算失败：" + e.getMessage(),
                        userId, map("workerId", userId, "error", e.getMessage())));
                continue;
            }
            double storedScore = dbl(row.get("score"));
            String storedLevel = text(row.get("level"));
            boolean scoreDiff = Math.abs(storedScore - live.score()) > 0.05;
            boolean levelDiff = !Objects.equals(storedLevel, live.level());
            if (scoreDiff || levelDiff) {
                issues.add(issue("review_score", REVIEW_SCORE, "SCORE_STALE",
                        "维修工 #" + userId + " seller_scores 与实时评价计算不一致：存储 "
                                + storedScore + "/" + storedLevel + "，实时 " + live.score() + "/" + live.level(),
                        userId, map("workerId", userId, "storedScore", storedScore, "storedLevel", storedLevel,
                                "liveScore", live.score(), "liveLevel", live.level())));
            }
        }
        // 评价与工单维修工不一致
        List<Map<String, Object>> workerMismatch = jdbc.queryForList("""
                SELECT r.id, r.order_id, r.worker_id, o.assignee_id, o.status
                  FROM repair_review r JOIN repair_order o ON o.id = r.order_id
                 WHERE r.worker_id <> o.assignee_id
                 ORDER BY r.id
                """);
        for (Map<String, Object> r : workerMismatch) {
            long id = num(r.get("id"));
            issues.add(issue("review_score", REVIEW_SCORE, "REVIEW_WORKER_MISMATCH",
                    "评价 #" + id + " 归属维修工 #" + num(r.get("worker_id"))
                            + "，但工单 #" + num(r.get("order_id")) + " 责任维修工为 #" + num(r.get("assignee_id")),
                    id, map("reviewId", id, "orderId", r.get("order_id"), "reviewWorkerId", r.get("worker_id"),
                            "orderAssigneeId", r.get("assignee_id"), "orderStatus", r.get("status"))));
        }
        List<Map<String, Object>> orphan = jdbc.queryForList("""
                SELECT r.id, r.order_id, r.worker_id, r.rating
                  FROM repair_review r LEFT JOIN repair_order o ON o.id = r.order_id
                 WHERE o.id IS NULL ORDER BY r.id
                """);
        for (Map<String, Object> r : orphan) {
            long id = num(r.get("id"));
            issues.add(issue("review_score", REVIEW_SCORE, "ORPHAN_REVIEW",
                    "评价 #" + id + " 指向不存在的工单 #" + num(r.get("order_id")),
                    id, map("reviewId", id, "orderId", r.get("order_id"),
                            "workerId", r.get("worker_id"), "rating", r.get("rating"))));
        }
        List<Map<String, Object>> invalidRating = jdbc.queryForList("""
                SELECT id, order_id, worker_id, rating FROM repair_review
                 WHERE rating < 1 OR rating > 5 ORDER BY id
                """);
        for (Map<String, Object> r : invalidRating) {
            long id = num(r.get("id"));
            issues.add(issue("review_score", REVIEW_SCORE, "INVALID_RATING",
                    "评价 #" + id + " 评分 " + r.get("rating") + " 超出 1~5 范围",
                    id, map("reviewId", id, "orderId", r.get("order_id"),
                            "workerId", r.get("worker_id"), "rating", r.get("rating"))));
        }
        return issues;
    }

    // ---------------- 4. 房屋 vs 住户 vs 合同 ----------------

    private List<Issue> checkHouseResidentContract() {
        List<Issue> issues = new ArrayList<>();
        List<Map<String, Object>> houses = jdbc.queryForList("""
                SELECT h.id, h.project_id, h.building_no, h.unit_no, h.room_no, h.status,
                       COALESCE(SUM(CASE WHEN r.status = 'ACTIVE' THEN 1 ELSE 0 END), 0) AS active_residents
                  FROM house h LEFT JOIN resident r ON r.house_id = h.id
                 GROUP BY h.id, h.project_id, h.building_no, h.unit_no, h.room_no, h.status
                 ORDER BY h.id
                """);
        for (Map<String, Object> h : houses) {
            String status = text(h.get("status"));
            long active = num(h.get("active_residents"));
            boolean vacantWithResident = ("VACANT".equals(status) || "SOLD_UNOCCUPIED".equals(status)) && active > 0;
            boolean occupiedWithoutResident = ("OCCUPIED".equals(status) || "NORMAL".equals(status)) && active == 0;
            if (!vacantWithResident && !occupiedWithoutResident) {
                continue;
            }
            long id = num(h.get("id"));
            String msg = occupiedWithoutResident
                    ? "房屋 #" + id + " 状态 " + status + "，但没有有效住户"
                    : "房屋 #" + id + " 状态 " + status + "，但有 " + active + " 名有效住户";
            issues.add(issue("house_resident_contract", HOUSE, "HOUSE_RESIDENT_STATUS", msg, id,
                    map("houseId", id, "projectId", h.get("project_id"), "roomNo", h.get("room_no"),
                            "status", status, "activeResidents", active)));
        }
        List<Map<String, Object>> residentOrphans = jdbc.queryForList("""
                SELECT r.id, r.house_id, r.user_id, r.role, r.status
                  FROM resident r LEFT JOIN house h ON h.id = r.house_id
                 WHERE h.id IS NULL ORDER BY r.id
                """);
        for (Map<String, Object> r : residentOrphans) {
            long id = num(r.get("id"));
            issues.add(issue("house_resident_contract", HOUSE, "ORPHAN_RESIDENT",
                    "住户记录 #" + id + " 指向不存在的房屋 #" + num(r.get("house_id")),
                    id, map("residentId", id, "houseId", r.get("house_id"), "userId", r.get("user_id"),
                            "role", r.get("role"), "status", r.get("status"))));
        }
        List<Map<String, Object>> contracts = jdbc.queryForList("""
                SELECT c.id, c.project_id AS contract_project, c.house_id, c.lessee_resident_id,
                       c.status AS contract_status, h.id AS house_exists, h.project_id AS house_project,
                       r.id AS resident_exists, r.house_id AS resident_house, r.status AS resident_status
                  FROM lease_contract c
                  LEFT JOIN house h ON h.id = c.house_id
                  LEFT JOIN resident r ON r.id = c.lessee_resident_id
                 WHERE h.id IS NULL OR r.id IS NULL OR r.house_id <> c.house_id
                    OR c.project_id <> h.project_id
                    OR (c.status = 'ACTIVE' AND r.status <> 'ACTIVE')
                 ORDER BY c.id
                """);
        for (Map<String, Object> c : contracts) {
            long id = num(c.get("id"));
            List<String> reasons = new ArrayList<>();
            if (c.get("house_exists") == null) {
                reasons.add("合同房屋 #" + num(c.get("house_id")) + " 不存在");
            }
            if (c.get("resident_exists") == null) {
                reasons.add("承租人 #" + num(c.get("lessee_resident_id")) + " 不存在");
            } else if (c.get("house_exists") != null && num(c.get("resident_house")) != num(c.get("house_id"))) {
                reasons.add("承租人所属房屋 #" + num(c.get("resident_house")) + " 与合同房屋 #"
                        + num(c.get("house_id")) + " 不一致");
            }
            if (c.get("house_exists") != null && num(c.get("contract_project")) != num(c.get("house_project"))) {
                reasons.add("合同小区 #" + num(c.get("contract_project")) + " 与房屋所属小区 #"
                        + num(c.get("house_project")) + " 不一致");
            }
            if ("ACTIVE".equals(text(c.get("contract_status"))) && c.get("resident_exists") != null
                    && !"ACTIVE".equals(text(c.get("resident_status")))) {
                reasons.add("合同生效但承租人状态为 " + c.get("resident_status"));
            }
            if (reasons.isEmpty()) {
                continue;
            }
            issues.add(issue("house_resident_contract", HOUSE, "LEASE_CONTRACT_MISMATCH",
                    "合同 #" + id + " 与房屋/住户不一致：" + String.join("；", reasons), id,
                    map("contractId", id, "houseId", c.get("house_id"), "lesseeResidentId", c.get("lessee_resident_id"),
                            "contractStatus", c.get("contract_status"), "houseProject", c.get("house_project"),
                            "contractProject", c.get("contract_project"), "reasons", reasons)));
        }
        return issues;
    }

    // ---------------- 5. 车位 vs 车辆 ----------------

    private List<Issue> checkParkingVehicle() {
        List<Issue> issues = new ArrayList<>();
        List<Map<String, Object>> vehicles = jdbc.queryForList("""
                SELECT v.id, v.plate_no, v.vehicle_type, v.project_id AS vehicle_project, v.space_id,
                       v.house_id, v.status, s.id AS space_exists, s.code AS space_code,
                       s.project_id AS space_project, h.id AS house_exists, h.project_id AS house_project
                  FROM vehicle v
                  LEFT JOIN parking_space s ON s.id = v.space_id
                  LEFT JOIN house h ON h.id = v.house_id
                 WHERE (v.space_id IS NOT NULL AND (s.id IS NULL OR s.project_id <> v.project_id))
                    OR (v.house_id IS NOT NULL AND (h.id IS NULL OR h.project_id <> v.project_id))
                 ORDER BY v.id
                """);
        for (Map<String, Object> v : vehicles) {
            long id = num(v.get("id"));
            List<String> reasons = new ArrayList<>();
            if (v.get("space_id") != null) {
                if (v.get("space_exists") == null) {
                    reasons.add("车位 #" + num(v.get("space_id")) + " 不存在");
                } else if (num(v.get("space_project")) != num(v.get("vehicle_project"))) {
                    reasons.add("车位所属小区 #" + num(v.get("space_project")) + " 与车辆小区 #"
                            + num(v.get("vehicle_project")) + " 不一致");
                }
            }
            if (v.get("house_id") != null) {
                if (v.get("house_exists") == null) {
                    reasons.add("绑定房屋 #" + num(v.get("house_id")) + " 不存在");
                } else if (num(v.get("house_project")) != num(v.get("vehicle_project"))) {
                    reasons.add("绑定房屋所属小区 #" + num(v.get("house_project")) + " 与车辆小区 #"
                            + num(v.get("vehicle_project")) + " 不一致");
                }
            }
            if (reasons.isEmpty()) {
                continue;
            }
            issues.add(issue("parking_vehicle", PARKING, "VEHICLE_SPACE_MISMATCH",
                    "车辆 #" + id + "（" + v.get("plate_no") + "）车位/房屋归属不一致：" + String.join("；", reasons),
                    id, map("vehicleId", id, "plateNo", v.get("plate_no"), "vehicleType", v.get("vehicle_type"),
                            "vehicleProject", v.get("vehicle_project"), "spaceId", v.get("space_id"),
                            "houseId", v.get("house_id"), "reasons", reasons)));
        }
        List<Map<String, Object>> spaces = jdbc.queryForList("""
                SELECT s.id, s.code, s.project_id, s.house_id, h.id AS house_exists, h.project_id AS house_project
                  FROM parking_space s LEFT JOIN house h ON h.id = s.house_id
                 WHERE s.house_id IS NOT NULL AND (h.id IS NULL OR h.project_id <> s.project_id)
                 ORDER BY s.id
                """);
        for (Map<String, Object> s : spaces) {
            long id = num(s.get("id"));
            String reason = s.get("house_exists") == null
                    ? "车位绑定房屋 #" + num(s.get("house_id")) + " 不存在"
                    : "车位小区 #" + num(s.get("project_id")) + " 与绑定房屋所属小区 #"
                    + num(s.get("house_project")) + " 不一致";
            issues.add(issue("parking_vehicle", PARKING, "SPACE_HOUSE_MISMATCH",
                    "车位 #" + id + "（" + s.get("code") + "）：" + reason, id,
                    map("spaceId", id, "code", s.get("code"), "projectId", s.get("project_id"),
                            "houseId", s.get("house_id"), "houseProject", s.get("house_project"))));
        }
        return issues;
    }

    // ---------------- 6. 余额 vs 流水 ----------------

    private List<Issue> checkAccountBalanceFlow() {
        List<Issue> issues = new ArrayList<>();
        List<Map<String, Object>> accounts = jdbc.queryForList("""
                SELECT id, project_id, house_id, owner_id, balance_fen
                  FROM account_balance ORDER BY id
                """);
        List<Map<String, Object>> flowStats = jdbc.queryForList("""
                SELECT account_id,
                       COALESCE(SUM(CASE WHEN direction = 'IN' THEN amount_fen ELSE 0 END), 0)
                       - COALESCE(SUM(CASE WHEN direction = 'OUT' THEN amount_fen ELSE 0 END), 0) AS flow_net,
                       COUNT(*) AS flow_count
                  FROM account_flow GROUP BY account_id
                """);
        Map<Long, Map<String, Object>> statsByAccount = new LinkedHashMap<>();
        for (Map<String, Object> f : flowStats) {
            statsByAccount.put(num(f.get("account_id")), f);
        }
        List<Map<String, Object>> latest = jdbc.queryForList("""
                SELECT f.account_id, f.balance_after_fen
                  FROM account_flow f
                  JOIN (SELECT account_id, MAX(id) AS max_id FROM account_flow GROUP BY account_id) x
                    ON x.account_id = f.account_id AND x.max_id = f.id
                """);
        Map<Long, Long> latestAfter = new LinkedHashMap<>();
        for (Map<String, Object> f : latest) {
            latestAfter.put(num(f.get("account_id")), num(f.get("balance_after_fen")));
        }
        for (Map<String, Object> a : accounts) {
            long id = num(a.get("id"));
            long balance = num(a.get("balance_fen"));
            Map<String, Object> stats = statsByAccount.get(id);
            long flowCount = stats == null ? 0 : num(stats.get("flow_count"));
            long flowNet = stats == null ? 0 : num(stats.get("flow_net"));
            Long last = latestAfter.get(id);
            List<String> reasons = new ArrayList<>();
            if (flowCount > 0) {
                if (balance != flowNet) {
                    reasons.add("余额 " + balance + " 分 ≠ 流水净额 " + flowNet + " 分");
                }
                if (last != null && last != balance) {
                    reasons.add("余额 " + balance + " 分 ≠ 最后一条流水余额 " + last + " 分");
                }
            } else if (balance != 0) {
                reasons.add("无流水但余额为 " + balance + " 分");
            }
            if (reasons.isEmpty()) {
                continue;
            }
            issues.add(issue("account_balance_flow", BALANCE, "ACCOUNT_BALANCE_MISMATCH",
                    "账户 #" + id + " 余额与流水不一致：" + String.join("；", reasons), id,
                    map("accountId", id, "projectId", a.get("project_id"), "houseId", a.get("house_id"),
                            "ownerId", a.get("owner_id"), "balanceFen", balance, "flowNetFen", flowNet,
                            "lastFlowAfterFen", last, "flowCount", flowCount)));
        }
        return issues;
    }

    // ---------------- 7. 巡检异常 vs 工单 ----------------

    private List<Issue> checkInspectionRepairOrder() {
        List<Issue> issues = new ArrayList<>();
        List<Map<String, Object>> records = jdbc.queryForList("""
                SELECT ir.id, ir.plan_id, ir.result, ir.abnormal_desc, ir.repair_order_id,
                       o.id AS order_exists, o.status AS order_status
                  FROM inspection_record ir
                  LEFT JOIN repair_order o ON o.id = ir.repair_order_id
                 WHERE (ir.result = 'ABNORMAL' AND (ir.repair_order_id IS NULL OR o.id IS NULL))
                    OR (ir.result <> 'ABNORMAL' AND ir.repair_order_id IS NOT NULL)
                 ORDER BY ir.id
                """);
        for (Map<String, Object> r : records) {
            long id = num(r.get("id"));
            String result = text(r.get("result"));
            String type;
            String message;
            if ("ABNORMAL".equals(result) && r.get("repair_order_id") == null) {
                type = "ABNORMAL_NO_ORDER";
                message = "异常巡检记录 #" + id + " 未关联维修工单";
            } else if ("ABNORMAL".equals(result)) {
                type = "ABNORMAL_ORDER_MISSING";
                message = "异常巡检记录 #" + id + " 关联的工单 #" + num(r.get("repair_order_id")) + " 不存在";
            } else {
                type = "NON_ABNORMAL_WITH_ORDER";
                message = "巡检记录 #" + id + " 结果为 " + result + "，却关联工单 #" + num(r.get("repair_order_id"));
            }
            issues.add(issue("inspection_repair_order", INSPECTION, type, message, id,
                    map("recordId", id, "planId", r.get("plan_id"), "result", result,
                            "repairOrderId", r.get("repair_order_id"), "abnormalDesc", r.get("abnormal_desc"),
                            "orderExists", r.get("order_exists"), "orderStatus", r.get("order_status"))));
        }
        return issues;
    }

    // ---------------- 8. 软删小区 vs 有效楼栋 ----------------

    private List<Issue> checkSoftDeletedProjectBuildings() {
        List<Issue> issues = new ArrayList<>();
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT p.id, p.name, p.deleted, COUNT(b.id) AS building_count,
                       GROUP_CONCAT(b.name ORDER BY b.id SEPARATOR '、') AS building_names
                  FROM project p JOIN building b ON b.project_id = p.id
                 WHERE p.deleted = 1
                 GROUP BY p.id, p.name, p.deleted ORDER BY p.id
                """);
        for (Map<String, Object> r : rows) {
            long id = num(r.get("id"));
            issues.add(issue("soft_deleted_project_buildings", PROJECT, "DELETED_PROJECT_WITH_BUILDINGS",
                    "小区 #" + id + "（" + r.get("name") + "）已软删，但仍有 " + num(r.get("building_count"))
                            + " 栋有效楼栋：" + text(r.get("building_names")),
                    id, map("projectId", id, "projectName", r.get("name"), "deleted", r.get("deleted"),
                            "buildingCount", r.get("building_count"), "buildingNames", r.get("building_names"))));
        }
        return issues;
    }
}

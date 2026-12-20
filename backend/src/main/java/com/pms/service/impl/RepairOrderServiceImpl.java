package com.pms.service.impl;

import com.pms.service.NotificationType;
import com.pms.audit.Audit;
import com.pms.common.BizException;
import com.pms.common.ErrorCode;
import com.pms.dto.request.CreateRepairOrderRequest;
import com.pms.dto.request.UpdateRepairOrderRequest;
import com.pms.dto.response.PageResult;
import com.pms.dto.response.RepairOrderResponse;
import com.pms.entity.RepairOrder;
import com.pms.entity.RepairOrderLog;
import com.pms.entity.SysUser;
import com.pms.repository.HouseRepository;
import com.pms.repository.RepairOrderLogRepository;
import com.pms.repository.RepairOrderRepository;
import com.pms.repository.ResidentRepository;
import com.pms.repository.SysUserRepository;
import com.pms.security.OwnershipChecker;
import com.pms.service.AuditLogService;
import com.pms.service.ConfigService;
import com.pms.service.FlowEngine;
import com.pms.security.DataScopeService;
import com.pms.service.NotificationService;
import com.pms.service.OrderStatusMachine;
import com.pms.service.RepairOrderService;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 工单业务实现。
 *
 * <p>列表支持三种排序：
 * <ul>
 *   <li>{@code comprehensive}（默认）：0.6 × 卖家分数/100 + 0.4 × 1/(1+发布天数/7)</li>
 *   <li>{@code latest}：按创建时间倒序</li>
 *   <li>{@code price_asc}：按材料费合计升序（工单无标价，用材料费近似）</li>
 * </ul>
 */
@Service
public class RepairOrderServiceImpl implements RepairOrderService {

    private static final List<String> ALLOWED_SORT = List.of("comprehensive", "latest", "price_asc");
    private static final int MAX_SCAN = 1000;

    private final RepairOrderRepository orderRepository;
    private final RepairOrderLogRepository logRepository;
    private final ResidentRepository residentRepository;
    private final HouseRepository houseRepository;
    private final SysUserRepository userRepository;
    private final OrderStatusMachine statusMachine;
    private final OwnershipChecker ownershipChecker;
    private final JdbcTemplate jdbc;
    private final FlowEngine flowEngine;
    private final ConfigService configService;
    private final DataScopeService dataScopeService;
    private final AuditLogService auditLogService;
    private final NotificationService notificationService;

    public RepairOrderServiceImpl(RepairOrderRepository orderRepository,
                                  RepairOrderLogRepository logRepository,
                                  ResidentRepository residentRepository,
                                  HouseRepository houseRepository,
                                  SysUserRepository userRepository,
                                  OrderStatusMachine statusMachine,
                                  OwnershipChecker ownershipChecker,
                                  JdbcTemplate jdbc,
                                  DataScopeService dataScopeService,
                                  AuditLogService auditLogService,
                                  NotificationService notificationService, FlowEngine flowEngine,
                                  ConfigService configService) {
        this.orderRepository = orderRepository;
        this.logRepository = logRepository;
        this.residentRepository = residentRepository;
        this.houseRepository = houseRepository;
        this.userRepository = userRepository;
        this.statusMachine = statusMachine;
        this.ownershipChecker = ownershipChecker;
        this.jdbc = jdbc;
        this.flowEngine = flowEngine;
        this.configService = configService;
        this.dataScopeService = dataScopeService;
        this.auditLogService = auditLogService;
        this.notificationService = notificationService;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    @Audit(module = "order", action = "ORDER_CREATE", target = "repair_order")
    public RepairOrderResponse create(CreateRepairOrderRequest request) {
        Long userId = ownershipChecker.currentUserId();
        if (!houseRepository.existsById(request.houseId())) {
            throw new BizException(ErrorCode.NOT_FOUND, "房屋不存在");
        }
        if (residentRepository.findByHouseIdAndUserIdAndStatus(request.houseId(), userId, "ACTIVE").isEmpty()) {
            throw new BizException(ErrorCode.FORBIDDEN, "无权为该房屋报修");
        }

        RepairOrder order = new RepairOrder();
        order.setHouseId(request.houseId());
        order.setCreatorId(userId);
        order.setCategory(request.category());
        order.setDescription(request.description());
        order.setUrgency(request.urgency() == null ? "NORMAL" : request.urgency());
        order.setSource("RESIDENT");
        order.setStatus(OrderStatusMachine.PENDING);
        RepairOrder saved = orderRepository.save(order);
        flowEngine.transition("REPAIR_ORDER", saved.getId(), "", OrderStatusMachine.SUBMIT, "提交报修");
        return toResponse(saved);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    @Audit(module = "order", action = "ORDER_CREATE_FROM_INSPECTION", target = "repair_order")
    public RepairOrderResponse createFromInspection(Long houseId, String category, String description, Long operatorId) {
        if (houseId == null || !houseRepository.existsById(houseId)) {
            throw new BizException(ErrorCode.NOT_FOUND, "房屋不存在，无法生成工单");
        }
        RepairOrder order = new RepairOrder();
        order.setHouseId(houseId);
        order.setCreatorId(operatorId);
        order.setCategory(category);
        order.setDescription(description);
        order.setUrgency("NORMAL");
        order.setSource("STAFF");
        // 走与住户报修相同的入口：创建即 PENDING（状态机表之外的初始状态）
        order.setStatus(OrderStatusMachine.PENDING);
        RepairOrder saved = orderRepository.saveAndFlush(order);
        flowEngine.transitionAs("REPAIR_ORDER", saved.getId(), "", OrderStatusMachine.SUBMIT, "STAFF", operatorId, "巡检异常自动生成");
        return toResponse(saved);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    @Audit(module = "order", action = "ORDER_UPDATE", target = "repair_order")
    public RepairOrderResponse update(Long id, UpdateRepairOrderRequest request) {
        RepairOrder order = load(id);
        ownershipChecker.assertOwner(order.getCreatorId());
        if (!OrderStatusMachine.PENDING.equals(order.getStatus())) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION, "仅待受理工单可修改");
        }
        order.setCategory(request.category());
        order.setDescription(request.description());
        if (request.urgency() != null) {
            order.setUrgency(request.urgency());
        }
        return toResponse(orderRepository.save(order));
    }

    @Override
    @Transactional(readOnly = true)
    public RepairOrderResponse detail(Long id) {
        RepairOrder order = load(id);
        boolean isCreator = order.getCreatorId().equals(ownershipChecker.currentUserId());
        if (!isCreator && !hasAnyAuthority("order:pool", "order:assign", "order:log")) {
            throw new BizException(ErrorCode.FORBIDDEN, "无权查看该工单");
        }
        return toResponse(order);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResult<RepairOrderResponse> list(int page, int pageSize, String category, String keyword, String sort) {
        String mode = (sort == null || sort.isBlank()) ? "comprehensive" : sort.toLowerCase();
        if (!ALLOWED_SORT.contains(mode)) {
            throw new BizException(ErrorCode.BUSINESS_RULE, "暂不支持该排序方式");
        }

        List<RepairOrder> all = orderRepository.searchAllByCreator(
                ownershipChecker.currentUserId(), statusMachine.activeStatuses(),
                blankToNull(category), blankToNull(keyword));
        int maxScan = Math.max(1, configService.getInt("order.list-max-scan", MAX_SCAN));
        if (all.size() > maxScan) {
            all = all.subList(0, maxScan);
        }

        Map<Long, String> levels = sellerLevels(all);
        Map<Long, Long> fees = materialFees(all);
        LocalDateTime now = LocalDateTime.now();
        Map<String, Double> rankCfg = rankConfig();

        Comparator<RepairOrder> comparator = switch (mode) {
            case "latest" -> Comparator.comparing(RepairOrder::getCreatedAt,
                    Comparator.nullsLast(Comparator.reverseOrder()));
            case "price_asc" -> Comparator.comparingLong(o -> fees.getOrDefault(o.getId(), 0L));
            default -> Comparator.comparingDouble((RepairOrder o) -> comprehensiveScore(o, levels, rankCfg, now))
                    .reversed();
        };
        List<RepairOrder> sorted = new ArrayList<>(all);
        sorted.sort(comparator);

        int p = Math.max(page, 1);
        int size = Math.min(Math.max(pageSize, 1), 50);
        int from = Math.min((p - 1) * size, sorted.size());
        int to = Math.min(from + size, sorted.size());
        List<RepairOrderResponse> content = sorted.subList(from, to).stream()
                .map(o -> toResponse(o, levels.get(o.getAssigneeId()), fees.getOrDefault(o.getId(), 0L)))
                .toList();

        int totalPages = (int) Math.ceil((double) sorted.size() / size);
        return new PageResult<>(content, sorted.size(), p, size, totalPages);
    }


    @Override
    @Transactional(readOnly = true)
    public List<RepairOrderResponse> reviewableOrders() {
        Long userId = ownershipChecker.currentUserId();
        List<RepairOrder> all = orderRepository.searchAllByCreator(
                userId, List.of(OrderStatusMachine.COMPLETED), null, null);
        Set<Long> reviewed = new HashSet<>(jdbc.queryForList("select order_id from repair_review", Long.class));
        Map<Long, String> levels = sellerLevels(all);
        Map<Long, Long> fees = materialFees(all);
        return all.stream()
                .filter(o -> o.getAssigneeId() != null && !reviewed.contains(o.getId()))
                .sorted(Comparator.comparing(RepairOrder::getCreatedAt,
                        Comparator.nullsLast(Comparator.reverseOrder())))
                .limit(50)
                .map(o -> toResponse(o, levels.get(o.getAssigneeId()), fees.getOrDefault(o.getId(), 0L)))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<RepairOrderResponse> reviewedOrders() {
        Long userId = ownershipChecker.currentUserId();
        List<RepairOrder> all = orderRepository.searchAllByCreator(
                userId, List.of(OrderStatusMachine.COMPLETED), null, null);
        Set<Long> reviewed = new HashSet<>(jdbc.queryForList(
                "select order_id from repair_review where reviewer_id = ?", Long.class, userId));
        Map<Long, String> levels = sellerLevels(all);
        Map<Long, Long> fees = materialFees(all);
        return all.stream()
                .filter(o -> reviewed.contains(o.getId()))
                .sorted(Comparator.comparing(RepairOrder::getCreatedAt,
                        Comparator.nullsLast(Comparator.reverseOrder())))
                .limit(50)
                .map(o -> toResponse(o, levels.get(o.getAssigneeId()), fees.getOrDefault(o.getId(), 0L)))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public PageResult<RepairOrderResponse> adminList(int page, int pageSize, String status, String category, String keyword) {
        String target = (status == null || status.isBlank()) ? OrderStatusMachine.PENDING : status;
        var result = orderRepository.search(List.of(target), blankToNull(category),
                blankToNull(keyword), dataScopeService.currentProjectScope(), pageable(page, pageSize));
        Map<Long, String> levels = sellerLevels(result.getContent());
        Map<Long, Long> fees = materialFees(result.getContent());
        return PageResult.of(result, o -> toResponse(o, levels.get(o.getAssigneeId()), fees.getOrDefault(o.getId(), 0L)));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    @Audit(module = "order", action = "ORDER_APPROVE", target = "repair_order")
    public RepairOrderResponse approve(Long id, Long assigneeId) {
        RepairOrder order = load(id);
        String from = order.getStatus();
        String to = flowEngine.transition("REPAIR_ORDER", id, from, OrderStatusMachine.ASSIGN, "审核通过，派单");

        Long operator = ownershipChecker.currentUserId();
        Long targetAssignee = assigneeId == null ? operator : assigneeId;
        SysUser assignee = userRepository.findById(targetAssignee)
                .orElseThrow(() -> new BizException(ErrorCode.BUSINESS_RULE, "指派的维修工不存在"));
        if (!"STAFF".equals(assignee.getUserType())) {
            throw new BizException(ErrorCode.BUSINESS_RULE, "只能指派给物业员工");
        }

        int affected = orderRepository.transitStatus(id, from, to, targetAssignee);
        if (affected == 0) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION, "工单状态已变化，请刷新后重试");
        }
        RepairOrder approved = load(id);
        notificationService.send(approved.getCreatorId(), NotificationType.ORDER, "报修工单已派单",
                "工单 #" + id + " 已派单，请保持电话畅通", id);
        return toResponse(approved);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    @Audit(module = "order", action = "ORDER_REJECT", target = "repair_order")
    public RepairOrderResponse reject(Long id, String reason) {
        if (reason == null || reason.isBlank()) {
            throw new BizException(ErrorCode.PARAM_REQUIRED, "驳回理由不能为空");
        }
        RepairOrder order = load(id);
        String from = order.getStatus();
        String to = flowEngine.transition("REPAIR_ORDER", id, from, OrderStatusMachine.INVALIDATE, "审核驳回：" + reason);
        int affected = orderRepository.transitStatus(id, from, to, order.getAssigneeId());
        if (affected == 0) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION, "工单状态已变化，请刷新后重试");
        }
        RepairOrder rejected = load(id);
        notificationService.send(rejected.getCreatorId(), NotificationType.ORDER, "报修工单被驳回",
                "工单 #" + id + " 被驳回：" + reason, id);
        return toResponse(rejected);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    @Audit(module = "order", action = "ORDER_CANCEL", target = "repair_order")
    public RepairOrderResponse cancel(Long id) {
        RepairOrder order = load(id);
        ownershipChecker.assertOwner(order.getCreatorId());
        String from = order.getStatus();
        String to = flowEngine.transition("REPAIR_ORDER", id, from, OrderStatusMachine.CANCEL, "住户撤销");
        int affected = orderRepository.transitStatus(id, from, to, order.getAssigneeId());
        if (affected == 0) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION, "工单状态已变化，请刷新后重试");
        }
        return toResponse(load(id));
    }

    // ---------------- 排序与展示辅助 ----------------

    /** 综合排序：0.6 × 卖家分数/100 + 0.4 × 1/(1+天数/7)。 */
    private double comprehensiveScore(RepairOrder order, Map<Long, String> levels,
                                      Map<String, Double> cfg, LocalDateTime now) {
        double wSeller = cfg.getOrDefault("rank.weight.seller", 0.6);
        double wFresh = cfg.getOrDefault("rank.weight.freshness", 0.4);
        double freshDays = cfg.getOrDefault("rank.fresh_days", 7.0);
        double defaultScore = cfg.getOrDefault("rank.default_seller_score", 35.0);

        double sellerScore = defaultScore;
        Double actual = assigneeScore(order.getAssigneeId());
        if (actual != null) {
            sellerScore = actual;
        }
        double days = order.getCreatedAt() == null ? 0
                : Math.max(0, Duration.between(order.getCreatedAt(), now).toDays());
        double freshness = 1.0 / (1.0 + days / freshDays);
        return wSeller * sellerScore / 100.0 + wFresh * freshness;
    }

    private Map<String, Double> rankConfig() {
        Map<String, Double> cfg = new HashMap<>();
        jdbc.query("SELECT config_key, config_value FROM ranking_config WHERE config_key LIKE 'rank.%'",
                rs -> {
                    try {
                        cfg.put(rs.getString("config_key"), Double.parseDouble(rs.getString("config_value")));
                    } catch (NumberFormatException ignored) {
                        // 配置非法时用默认值
                    }
                });
        return cfg;
    }

    private Double assigneeScore(Long assigneeId) {
        if (assigneeId == null) {
            return null;
        }
        List<Double> rows = jdbc.query(
                "SELECT score FROM seller_scores WHERE user_id = ?",
                (rs, i) -> rs.getDouble("score"), assigneeId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    /** 批量取卖家等级；无记录时返回 null（前端不显示徽章）。 */
    private Map<Long, String> sellerLevels(List<RepairOrder> orders) {
        Map<Long, String> map = new HashMap<>();
        for (RepairOrder o : orders) {
            Long assignee = o.getAssigneeId();
            if (assignee != null && !map.containsKey(assignee)) {
                List<String> levels = jdbc.query(
                        "SELECT level FROM seller_scores WHERE user_id = ?",
                        (rs, i) -> rs.getString("level"), assignee);
                if (!levels.isEmpty()) {
                    map.put(assignee, levels.get(0));
                }
            }
        }
        return map;
    }

    /** 批量取材料费合计（分）。 */
    private Map<Long, Long> materialFees(List<RepairOrder> orders) {
        Map<Long, Long> map = new HashMap<>();
        if (orders.isEmpty()) {
            return map;
        }
        for (RepairOrder o : orders) {
            List<Long> sums = jdbc.query(
                    "SELECT COALESCE(SUM(amount_fen),0) FROM repair_material WHERE order_id = ?",
                    (rs, i) -> rs.getLong(1), o.getId());
            map.put(o.getId(), sums.isEmpty() ? 0L : sums.get(0));
        }
        return map;
    }

    private RepairOrderResponse toResponse(RepairOrder order) {
        return toResponse(order, sellerLevelOf(order.getAssigneeId()), materialFeeOf(order.getId()));
    }

    private RepairOrderResponse toResponse(RepairOrder order, String level, long fee) {
        return RepairOrderResponse.of(order, level, fee);
    }

    private String sellerLevelOf(Long assigneeId) {
        if (assigneeId == null) {
            return null;
        }
        List<String> rows = jdbc.query("SELECT level FROM seller_scores WHERE user_id = ?",
                (rs, i) -> rs.getString("level"), assigneeId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private long materialFeeOf(Long orderId) {
        List<Long> rows = jdbc.query("SELECT COALESCE(SUM(amount_fen),0) FROM repair_material WHERE order_id = ?",
                (rs, i) -> rs.getLong(1), orderId);
        return rows.isEmpty() ? 0L : rows.get(0);
    }

    private RepairOrder load(Long id) {
        return orderRepository.findById(id)
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, "工单不存在"));
    }

    private void writeLog(Long orderId, String action, String from, String to, Long operator, String remark) {
        RepairOrderLog log = new RepairOrderLog();
        log.setOrderId(orderId);
        log.setAction(action);
        log.setFromStatus(from);
        log.setToStatus(to);
        log.setOperatorId(operator);
        log.setRemark(remark);
        logRepository.save(log);
    }

    private org.springframework.data.domain.Pageable pageable(int page, int pageSize) {
        int p = page < 1 ? 1 : page;
        int size = pageSize < 1 ? 20 : Math.min(pageSize, 50);
        return org.springframework.data.domain.PageRequest.of(p - 1, size,
                org.springframework.data.domain.Sort.by(
                        org.springframework.data.domain.Sort.Direction.DESC, "createdAt"));
    }

    private String blankToNull(String value) {
        return (value == null || value.isBlank()) ? null : value;
    }

    private boolean hasAnyAuthority(String... authorities) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null) {
            return false;
        }
        List<String> owned = auth.getAuthorities().stream().map(GrantedAuthority::getAuthority).toList();
        for (String a : authorities) {
            if (owned.contains(a)) {
                return true;
            }
        }
        return false;
    }
}

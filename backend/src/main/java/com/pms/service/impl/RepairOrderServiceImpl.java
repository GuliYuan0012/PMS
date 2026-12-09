package com.pms.service.impl;

import com.pms.common.BizException;
import com.pms.common.ErrorCode;
import com.pms.dto.request.CreateRepairOrderRequest;
import com.pms.dto.request.UpdateRepairOrderRequest;
import com.pms.dto.response.PageResult;
import com.pms.dto.response.RepairOrderResponse;
import com.pms.entity.RepairOrder;
import com.pms.entity.RepairOrderLog;
import com.pms.repository.RepairOrderLogRepository;
import com.pms.repository.RepairOrderRepository;
import com.pms.security.OwnershipChecker;
import com.pms.service.OrderStatusMachine;
import com.pms.service.RepairOrderService;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 工单业务实现。
 *
 * <p>所有状态变更都经 {@link OrderStatusMachine#next} 校验，并写 {@code repair_order_log} 留痕。
 */
@Service
public class RepairOrderServiceImpl implements RepairOrderService {

    private final RepairOrderRepository orderRepository;
    private final RepairOrderLogRepository logRepository;
    private final OrderStatusMachine statusMachine;
    private final OwnershipChecker ownershipChecker;

    public RepairOrderServiceImpl(RepairOrderRepository orderRepository,
                                  RepairOrderLogRepository logRepository,
                                  OrderStatusMachine statusMachine,
                                  OwnershipChecker ownershipChecker) {
        this.orderRepository = orderRepository;
        this.logRepository = logRepository;
        this.statusMachine = statusMachine;
        this.ownershipChecker = ownershipChecker;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public RepairOrderResponse create(CreateRepairOrderRequest request) {
        Long userId = ownershipChecker.currentUserId();
        RepairOrder order = new RepairOrder();
        order.setHouseId(request.houseId());
        order.setCreatorId(userId);
        order.setCategory(request.category());
        order.setDescription(request.description());
        order.setUrgency(request.urgency() == null ? "NORMAL" : request.urgency());
        order.setSource("RESIDENT");
        order.setStatus(OrderStatusMachine.PENDING);
        RepairOrder saved = orderRepository.save(order);
        writeLog(saved.getId(), OrderStatusMachine.SUBMIT, null, OrderStatusMachine.PENDING, userId, "提交报修");
        return RepairOrderResponse.of(saved);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public RepairOrderResponse update(Long id, UpdateRepairOrderRequest request) {
        RepairOrder order = load(id);
        ownershipChecker.assertOwner(order.getCreatorId());
        // 只有待受理可改；非法状态抛 2001
        if (!statusMachine.canTransit(order.getStatus(), OrderStatusMachine.ASSIGN)
                && !OrderStatusMachine.PENDING.equals(order.getStatus())) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION, "当前状态不允许修改");
        }
        if (!OrderStatusMachine.PENDING.equals(order.getStatus())) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION, "仅待受理工单可修改");
        }
        order.setCategory(request.category());
        order.setDescription(request.description());
        if (request.urgency() != null) {
            order.setUrgency(request.urgency());
        }
        return RepairOrderResponse.of(orderRepository.save(order));
    }

    @Override
    @Transactional(readOnly = true)
    public RepairOrderResponse detail(Long id) {
        RepairOrder order = load(id);
        ownershipChecker.assertOwner(order.getCreatorId());
        return RepairOrderResponse.of(order);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResult<RepairOrderResponse> list(int page, int pageSize, String category, String keyword, String sort) {
        Pageable pageable = pageable(page, pageSize, sort);
        Page<RepairOrder> result = orderRepository.search(
                statusMachine.activeStatuses(), blankToNull(category), blankToNull(keyword), pageable);
        return PageResult.of(result, RepairOrderResponse::of);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResult<RepairOrderResponse> adminList(int page, int pageSize, String status, String category, String keyword) {
        String target = (status == null || status.isBlank()) ? OrderStatusMachine.PENDING : status;
        Page<RepairOrder> result = orderRepository.search(List.of(target), blankToNull(category), blankToNull(keyword),
                pageable(page, pageSize, null));
        return PageResult.of(result, RepairOrderResponse::of);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public RepairOrderResponse approve(Long id, Long assigneeId) {
        RepairOrder order = load(id);
        String from = order.getStatus();
        String to = statusMachine.next(from, OrderStatusMachine.ASSIGN);
        Long operator = ownershipChecker.currentUserId();
        order.setStatus(to);
        order.setAssigneeId(assigneeId == null ? operator : assigneeId);
        RepairOrder saved = orderRepository.save(order);
        writeLog(id, OrderStatusMachine.ASSIGN, from, to, operator, "审核通过，派单");
        return RepairOrderResponse.of(saved);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public RepairOrderResponse reject(Long id, String reason) {
        if (reason == null || reason.isBlank()) {
            // 驳回理由必填 → 参数错误 1001
            throw new BizException(ErrorCode.PARAM_REQUIRED, "驳回理由不能为空");
        }
        RepairOrder order = load(id);
        String from = order.getStatus();
        String to = statusMachine.next(from, OrderStatusMachine.INVALIDATE);
        Long operator = ownershipChecker.currentUserId();
        order.setStatus(to);
        RepairOrder saved = orderRepository.save(order);
        writeLog(id, OrderStatusMachine.INVALIDATE, from, to, operator, "审核驳回：" + reason);
        return RepairOrderResponse.of(saved);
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

    private Pageable pageable(int page, int pageSize, String sort) {
        int p = page < 1 ? 1 : page;
        int size = pageSize < 1 ? 20 : Math.min(pageSize, 50);
        // 目前只支持"最新发布"：按创建时间倒序
        Sort order = Sort.by(Sort.Direction.DESC, "createdAt");
        return PageRequest.of(p - 1, size, order);
    }

    private String blankToNull(String value) {
        return (value == null || value.isBlank()) ? null : value;
    }

    /** 当前登录人是否为物业员工/超管，用于区分数据范围（预留）。 */
    private boolean isStaff() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null) {
            return false;
        }
        return auth.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch(a -> a.startsWith("order:assign") || a.startsWith("order:pool"));
    }

    private LocalDateTime now() {
        return LocalDateTime.now();
    }
}
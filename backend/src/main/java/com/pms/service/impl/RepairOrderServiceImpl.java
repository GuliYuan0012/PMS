package com.pms.service.impl;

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
import com.pms.service.OrderStatusMachine;
import com.pms.service.RepairOrderService;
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
 * <p>状态变更一律经 {@link OrderStatusMachine#next} 校验，并写 {@code repair_order_log} 留痕；
 * 住户侧查询在 SQL 层就按 {@code creator_id} 过滤，避免越权读取。
 */
@Service
public class RepairOrderServiceImpl implements RepairOrderService {

    private final RepairOrderRepository orderRepository;
    private final RepairOrderLogRepository logRepository;
    private final ResidentRepository residentRepository;
    private final HouseRepository houseRepository;
    private final SysUserRepository userRepository;
    private final OrderStatusMachine statusMachine;
    private final OwnershipChecker ownershipChecker;

    public RepairOrderServiceImpl(RepairOrderRepository orderRepository,
                                  RepairOrderLogRepository logRepository,
                                  ResidentRepository residentRepository,
                                  HouseRepository houseRepository,
                                  SysUserRepository userRepository,
                                  OrderStatusMachine statusMachine,
                                  OwnershipChecker ownershipChecker) {
        this.orderRepository = orderRepository;
        this.logRepository = logRepository;
        this.residentRepository = residentRepository;
        this.houseRepository = houseRepository;
        this.userRepository = userRepository;
        this.statusMachine = statusMachine;
        this.ownershipChecker = ownershipChecker;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public RepairOrderResponse create(CreateRepairOrderRequest request) {
        Long userId = ownershipChecker.currentUserId();
        // 数据权限：只能为"自己名下的房屋"报修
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
        writeLog(saved.getId(), OrderStatusMachine.SUBMIT, null, OrderStatusMachine.PENDING, userId, "提交报修");
        return RepairOrderResponse.of(saved);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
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
        return RepairOrderResponse.of(orderRepository.save(order));
    }

    @Override
    @Transactional(readOnly = true)
    public RepairOrderResponse detail(Long id) {
        RepairOrder order = load(id);
        boolean isCreator = order.getCreatorId().equals(ownershipChecker.currentUserId());
        // 创建人可看；具备工单池/派单权限的物业员工也可看
        if (!isCreator && !hasAnyAuthority("order:pool", "order:assign", "order:log")) {
            throw new BizException(ErrorCode.FORBIDDEN, "无权查看该工单");
        }
        return RepairOrderResponse.of(order);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResult<RepairOrderResponse> list(int page, int pageSize, String category, String keyword, String sort) {
        if (sort != null && !sort.isBlank() && !"latest".equalsIgnoreCase(sort)) {
            // 目前只实现"最新发布"排序，其他值显式拒绝，避免前端误以为生效
            throw new BizException(ErrorCode.BUSINESS_RULE, "暂不支持该排序方式");
        }
        Pageable pageable = pageable(page, pageSize);
        Page<RepairOrder> result = orderRepository.searchByCreator(
                ownershipChecker.currentUserId(),
                statusMachine.activeStatuses(), blankToNull(category), blankToNull(keyword), pageable);
        return PageResult.of(result, RepairOrderResponse::of);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResult<RepairOrderResponse> adminList(int page, int pageSize, String status, String category, String keyword) {
        String target = (status == null || status.isBlank()) ? OrderStatusMachine.PENDING : status;
        Page<RepairOrder> result = orderRepository.search(List.of(target), blankToNull(category),
                blankToNull(keyword), pageable(page, pageSize));
        return PageResult.of(result, RepairOrderResponse::of);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public RepairOrderResponse approve(Long id, Long assigneeId) {
        RepairOrder order = load(id);
        String from = order.getStatus();
        String to = statusMachine.next(from, OrderStatusMachine.ASSIGN);

        Long operator = ownershipChecker.currentUserId();
        Long targetAssignee = assigneeId == null ? operator : assigneeId;
        // 只能派给物业员工，防止派给住户或不存在的账号
        SysUser assignee = userRepository.findById(targetAssignee)
                .orElseThrow(() -> new BizException(ErrorCode.BUSINESS_RULE, "指派的维修工不存在"));
        if (!"STAFF".equals(assignee.getUserType())) {
            throw new BizException(ErrorCode.BUSINESS_RULE, "只能指派给物业员工");
        }

        // 条件更新：只有仍处于 from 状态才会成功，防止并发重复流转
        int affected = orderRepository.transitStatus(id, from, to, targetAssignee);
        if (affected == 0) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION, "工单状态已变化，请刷新后重试");
        }
        writeLog(id, OrderStatusMachine.ASSIGN, from, to, operator, "审核通过，派单");
        return RepairOrderResponse.of(load(id));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public RepairOrderResponse reject(Long id, String reason) {
        if (reason == null || reason.isBlank()) {
            throw new BizException(ErrorCode.PARAM_REQUIRED, "驳回理由不能为空");
        }
        RepairOrder order = load(id);
        String from = order.getStatus();
        String to = statusMachine.next(from, OrderStatusMachine.INVALIDATE);
        int affected = orderRepository.transitStatus(id, from, to, order.getAssigneeId());
        if (affected == 0) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION, "工单状态已变化，请刷新后重试");
        }
        writeLog(id, OrderStatusMachine.INVALIDATE, from, to, ownershipChecker.currentUserId(), "审核驳回：" + reason);
        return RepairOrderResponse.of(load(id));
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

    private Pageable pageable(int page, int pageSize) {
        int p = page < 1 ? 1 : page;
        int size = pageSize < 1 ? 20 : Math.min(pageSize, 50);
        // 目前只支持"最新发布"：按创建时间倒序
        return PageRequest.of(p - 1, size, Sort.by(Sort.Direction.DESC, "createdAt"));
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

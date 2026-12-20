package com.pms.service.impl;

import com.pms.service.NotificationType;
import com.pms.common.BizException;
import com.pms.common.ErrorCode;
import com.pms.dto.request.CreateReviewRequest;
import com.pms.dto.response.PageResult;
import com.pms.dto.response.ReviewResponse;
import com.pms.entity.RepairOrder;
import com.pms.entity.RepairReview;
import com.pms.repository.RepairOrderRepository;
import com.pms.service.AuditLogService;
import com.pms.service.NotificationService;
import com.pms.repository.RepairReviewRepository;
import com.pms.security.OwnershipChecker;
import com.pms.service.OrderStatusMachine;
import com.pms.service.SellerScoreService;
import com.pms.service.ReviewService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 评价业务实现。 */
@Service
public class ReviewServiceImpl implements ReviewService {

    private final RepairReviewRepository reviewRepository;
    private final RepairOrderRepository orderRepository;
    private final OwnershipChecker ownershipChecker;
    private final SellerScoreService sellerScoreService;
    private final AuditLogService auditLogService;
    private final NotificationService notificationService;

    public ReviewServiceImpl(RepairReviewRepository reviewRepository,
                             RepairOrderRepository orderRepository,
                             OwnershipChecker ownershipChecker,
                             SellerScoreService sellerScoreService,
                             AuditLogService auditLogService,
                             NotificationService notificationService) {
        this.reviewRepository = reviewRepository;
        this.orderRepository = orderRepository;
        this.ownershipChecker = ownershipChecker;
        this.sellerScoreService = sellerScoreService;
        this.auditLogService = auditLogService;
        this.notificationService = notificationService;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ReviewResponse create(Long orderId, CreateReviewRequest request) {
        RepairOrder order = orderRepository.findById(orderId)
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, "工单不存在"));

        // 只有报修人（映射中的"买家"）能评价
        ownershipChecker.assertOwner(order.getCreatorId());

        // 只有已完成（COMPLETED）的工单可评价
        if (!OrderStatusMachine.COMPLETED.equals(order.getStatus())) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION, "仅已完成的工单可以评价");
        }
        // 一单一评
        if (reviewRepository.existsByOrderId(orderId)) {
            throw new BizException(ErrorCode.STATE_CONFLICT, "该工单已评价过");
        }

        if (order.getAssigneeId() == null) {
            // 没有维修工就无法挂到某人名下，评价会永远查不到 → 直接拒绝
            throw new BizException(ErrorCode.BUSINESS_RULE, "该工单没有可评价的维修工");
        }

        RepairReview review = new RepairReview();
        review.setOrderId(orderId);
        review.setReviewerId(ownershipChecker.currentUserId());
        review.setWorkerId(order.getAssigneeId());
        review.setRating(request.rating());
        review.setContent(request.content());
        try {
            ReviewResponse response = ReviewResponse.of(reviewRepository.saveAndFlush(review));
            // 触发卖家评分重算（同一事务内，flush 后可见新评价）
            sellerScoreService.recalculate(review.getWorkerId(), "评价提交");
            auditLogService.record(review.getReviewerId(), "REVIEW_CREATE", "repair_review:" + review.getId(), "order=" + orderId + ",rating=" + request.rating());
            notificationService.send(review.getWorkerId(), NotificationType.ORDER, "收到新评价",
                    "工单 #" + orderId + " 收到 " + request.rating() + " 星评价", orderId);
            return response;
        } catch (DataIntegrityViolationException ex) {
            // uk_review_order 兜底：并发提交时仍只允许一条
            throw new BizException(ErrorCode.STATE_CONFLICT, "该工单已评价过");
        }
    }

    @Override
    @Transactional(readOnly = true)
    public PageResult<ReviewResponse> listByWorker(Long workerId, int page, int pageSize) {
        int p = Math.max(page, 1);
        int size = Math.min(Math.max(pageSize, 1), 50);
        Page<RepairReview> result = reviewRepository.findByWorkerId(workerId,
                PageRequest.of(p - 1, size, Sort.by(Sort.Direction.DESC, "createdAt")));
        return PageResult.of(result, ReviewResponse::of);
    }
}
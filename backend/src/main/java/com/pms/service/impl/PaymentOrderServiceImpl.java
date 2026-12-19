package com.pms.service.impl;

import com.pms.common.BizException;
import com.pms.common.ErrorCode;
import com.pms.dto.response.PageResult;
import com.pms.dto.response.PaymentResponse;
import com.pms.entity.Bill;
import com.pms.entity.Payment;
import com.pms.repository.BillRepository;
import com.pms.repository.PaymentRepository;
import com.pms.repository.ResidentRepository;
import com.pms.security.DataScopeService;
import com.pms.security.OwnershipChecker;
import com.pms.service.ConfigService;
import com.pms.service.PaymentOrderService;
import com.pms.service.AuditLogService;
import com.pms.service.PaymentStatusMachine;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 订单（支付流水）业务实现。 */
@Service
public class PaymentOrderServiceImpl implements PaymentOrderService {

    private static final Logger log = LoggerFactory.getLogger(PaymentOrderServiceImpl.class);
    private static final List<String> PAYABLE_BILL_STATUS = List.of("PENDING", "OVERDUE", "PARTIAL");

    private final PaymentRepository paymentRepository;
    private final BillRepository billRepository;
    private final PaymentStatusMachine statusMachine;
    private final OwnershipChecker ownershipChecker;
    private final ResidentRepository residentRepository;
    private final AuditLogService auditLogService;
    private final DataScopeService dataScopeService;
    private final ConfigService configService;

    @jakarta.persistence.PersistenceContext
    private jakarta.persistence.EntityManager entityManager;

    public PaymentOrderServiceImpl(PaymentRepository paymentRepository,
                                   BillRepository billRepository,
                                   PaymentStatusMachine statusMachine,
                                   OwnershipChecker ownershipChecker,
                                   ResidentRepository residentRepository,
                                   AuditLogService auditLogService,
                                   DataScopeService dataScopeService,
                                   ConfigService configService) {
        this.paymentRepository = paymentRepository;
        this.billRepository = billRepository;
        this.statusMachine = statusMachine;
        this.ownershipChecker = ownershipChecker;
        this.residentRepository = residentRepository;
        this.auditLogService = auditLogService;
        this.dataScopeService = dataScopeService;
        this.configService = configService;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public PaymentResponse createIntent(Long billId, String channel) {
        Long buyerId = ownershipChecker.currentUserId();
        if (isStaffAccount()) {
            // 物业员工不参与交易：不能作为买家下单
            throw new BizException(ErrorCode.FORBIDDEN, "物业员工不能发起缴费订单");
        }
        Bill bill = billRepository.findById(billId)
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, "账单不存在"));
        // 数据权限：只能为自己名下的房屋缴费（防 IDOR：枚举 billId 读取他人账单）
        if (residentRepository.findByHouseIdAndUserIdAndStatus(bill.getHouseId(), buyerId, "ACTIVE").isEmpty()) {
            throw new BizException(ErrorCode.FORBIDDEN, "无权为该房屋缴费");
        }
        if (!PAYABLE_BILL_STATUS.contains(bill.getStatus())) {
            // 对应"商品不是 on_sale 不能下单"
            throw new BizException(ErrorCode.BUSINESS_RULE, "账单当前状态不可支付：" + bill.getStatus());
        }
        if (paymentRepository.existsByBillIdAndPayerIdAndStatus(billId, buyerId, PaymentStatusMachine.PENDING)) {
            throw new BizException(ErrorCode.DUPLICATE_SUBMIT, "你已有一笔进行中的订单");
        }
        long amount = bill.getAmountFen() - bill.getPaidFen();
        if (amount <= 0) {
            throw new BizException(ErrorCode.BUSINESS_RULE, "该账单已结清");
        }
        Payment payment = new Payment();
        payment.setBillId(billId);
        payment.setPayerId(buyerId);
        payment.setChannel(channel == null || channel.isBlank() ? "BANK" : channel);
        payment.setTradeNo("T" + UUID.randomUUID().toString().replace("-", ""));
        payment.setAmountFen(amount);
        payment.setStatus(PaymentStatusMachine.PENDING);
        try {
            Payment saved = paymentRepository.saveAndFlush(payment);
            // created_at 为 insertable=false，refresh 才能真正从库里读出来
            entityManager.refresh(saved);
            auditLogService.record(buyerId, "PAYMENT_CREATE", "payment:" + saved.getId(), "bill=" + billId + ",amountFen=" + amount);
            return PaymentResponse.of(saved);
        } catch (DataIntegrityViolationException ex) {
            // 生成列唯一索引兜底：同一买家同一账单只能有一笔进行中
            throw new BizException(ErrorCode.DUPLICATE_SUBMIT, "你已有一笔进行中的订单");
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public PaymentResponse confirm(Long id) {
        Payment payment = load(id);
        // 悲观锁锁定"商品"（账单），防并发确认
        Bill bill = billRepository.findWithLockById(payment.getBillId())
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, "账单不存在"));
        String to = statusMachine.next(payment.getStatus(), PaymentStatusMachine.CONFIRM);
        LocalDateTime now = LocalDateTime.now();
        payment.setStatus(to);
        payment.setConfirmedAt(now);
        payment.setPaidAt(now);
        paymentRepository.save(payment);

        bill.setPaidFen(bill.getPaidFen() + payment.getAmountFen());
        bill.setStatus(bill.getPaidFen() >= bill.getAmountFen() ? "PAID" : "PARTIAL");
        billRepository.save(bill);

        // 同一账单其他进行中的订单自动取消
        List<Payment> others = paymentRepository.findByBillIdAndStatus(payment.getBillId(), PaymentStatusMachine.PENDING);
        for (Payment other : others) {
            if (!other.getId().equals(payment.getId())) {
                other.setStatus(PaymentStatusMachine.CANCELED);
                other.setRemark("其他订单已确认，系统自动取消");
                paymentRepository.save(other);
            }
        }
        log.info("订单确认: id={}, billId={}, 取消其他 {} 笔", id, bill.getId(), others.size());
        auditLogService.record(ownershipChecker.currentUserId(), "PAYMENT_CONFIRM", "payment:" + id, "账单 " + bill.getId());
        return PaymentResponse.of(payment);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public PaymentResponse reject(Long id, String reason) {
        if (reason == null || reason.isBlank()) {
            throw new BizException(ErrorCode.PARAM_REQUIRED, "驳回理由不能为空");
        }
        Payment payment = load(id);
        String to = statusMachine.next(payment.getStatus(), PaymentStatusMachine.REJECT);
        payment.setStatus(to);
        payment.setRemark(reason);
        auditLogService.record(ownershipChecker.currentUserId(), "PAYMENT_REJECT", "payment:" + id, reason);
        return PaymentResponse.of(paymentRepository.save(payment));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public PaymentResponse complete(Long id) {
        Payment payment = load(id);
        ownershipChecker.assertOwner(payment.getPayerId());
        String to = statusMachine.next(payment.getStatus(), PaymentStatusMachine.COMPLETE);
        payment.setStatus(to);
        payment.setCompletedAt(LocalDateTime.now());
        Payment saved = paymentRepository.save(payment);
        auditLogService.record(ownershipChecker.currentUserId(), "PAYMENT_COMPLETE", "payment:" + id, "账单已结清");
        return PaymentResponse.of(saved);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public PaymentResponse cancel(Long id) {
        Payment payment = load(id);
        ownershipChecker.assertOwner(payment.getPayerId());
        String to = statusMachine.next(payment.getStatus(), PaymentStatusMachine.CANCEL);
        payment.setStatus(to);
        payment.setRemark("买家取消");
        Payment saved = paymentRepository.save(payment);
        auditLogService.record(ownershipChecker.currentUserId(), "PAYMENT_CANCEL", "payment:" + id, "买家取消");
        return PaymentResponse.of(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public PaymentResponse detail(Long id) {
        Payment payment = load(id);
        if (!payment.getPayerId().equals(ownershipChecker.currentUserId()) && !hasAuthority("bill:read_all")) {
            throw new BizException(ErrorCode.FORBIDDEN, "无权查看他人的订单");
        }
        return PaymentResponse.of(payment);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResult<PaymentResponse> myOrders(int page, int pageSize, String role) {
        int p = Math.max(page, 1);
        int size = Math.min(Math.max(pageSize, 1), 50);
        var pageable = PageRequest.of(p - 1, size, Sort.by(Sort.Direction.DESC, "createdAt"));
        boolean seller = "seller".equalsIgnoreCase(role);
        if (seller && !hasAuthority("bill:read_all")) {
            throw new BizException(ErrorCode.FORBIDDEN, "无权查看卖方订单");
        }
        Page<Payment> result;
        if (seller) {
            Long scope = dataScopeService.currentProjectScope();
            result = scope == null ? paymentRepository.findAll(pageable)
                    : paymentRepository.findByProjectId(scope, pageable);
        } else {
            result = paymentRepository.findByPayerId(ownershipChecker.currentUserId(), pageable);
        }
        return PageResult.of(result, PaymentResponse::of);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int expireStale() {
        int expireHours = configService.getInt("payment.expire-hours", 48);
        LocalDateTime before = LocalDateTime.now().minusHours(expireHours);
        List<Payment> stale = paymentRepository.findByStatusAndCreatedAtBefore(PaymentStatusMachine.PENDING, before);
        for (Payment payment : stale) {
            payment.setStatus(PaymentStatusMachine.CANCELED);
            payment.setRemark("超过 " + expireHours + " 小时未确认，系统自动取消");
            paymentRepository.save(payment);
        }
        if (!stale.isEmpty()) {
            // 立即 flush：保证后续 JDBC 查询能看到状态变化
            paymentRepository.flush();
            log.info("自动取消超时订单 {} 笔", stale.size());
        }
        return stale.size();
    }

    private Payment load(Long id) {
        return paymentRepository.findById(id)
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, "订单不存在"));
    }

    private boolean isStaffAccount() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof com.pms.security.UserPrincipal principal)) {
            return false;
        }
        return !"RESIDENT".equals(principal.userType());
    }

    private boolean hasAuthority(String authority) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null) {
            return false;
        }
        return auth.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch(authority::equals);
    }
}
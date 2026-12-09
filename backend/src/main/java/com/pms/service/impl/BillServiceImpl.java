package com.pms.service.impl;

import com.pms.common.BizException;
import com.pms.common.ErrorCode;
import com.pms.dto.response.BillResponse;
import com.pms.entity.Resident;
import com.pms.repository.BillRepository;
import com.pms.repository.ResidentRepository;
import com.pms.security.OwnershipChecker;
import com.pms.service.BillService;
import java.util.List;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 住户账单查询实现。 */
@Service
public class BillServiceImpl implements BillService {

    private final BillRepository billRepository;
    private final ResidentRepository residentRepository;
    private final OwnershipChecker ownershipChecker;

    public BillServiceImpl(BillRepository billRepository,
                           ResidentRepository residentRepository,
                           OwnershipChecker ownershipChecker) {
        this.billRepository = billRepository;
        this.residentRepository = residentRepository;
        this.ownershipChecker = ownershipChecker;
    }

    @Override
    @Transactional(readOnly = true)
    public List<BillResponse> myBills(String status) {
        Long userId = ownershipChecker.currentUserId();
        List<Long> houseIds = residentRepository.findByUserIdAndStatus(userId, "ACTIVE")
                .stream().map(Resident::getHouseId).toList();
        if (houseIds.isEmpty()) {
            return List.of();
        }
        return billRepository.findByHouseIdInOrderByPeriodDesc(houseIds).stream()
                .filter(b -> status == null || status.isBlank() || status.equals(b.getStatus()))
                .map(BillResponse::of)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public BillResponse detail(Long id) {
        var bill = billRepository.findById(id)
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, "账单不存在"));
        boolean staff = hasAuthority("bill:read_all");
        if (!staff) {
            Long userId = ownershipChecker.currentUserId();
            if (residentRepository.findByHouseIdAndUserIdAndStatus(bill.getHouseId(), userId, "ACTIVE").isEmpty()) {
                throw new BizException(ErrorCode.FORBIDDEN, "无权查看该账单");
            }
        }
        return BillResponse.of(bill);
    }

    private boolean hasAuthority(String code) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null) {
            return false;
        }
        return auth.getAuthorities().stream().map(GrantedAuthority::getAuthority).anyMatch(code::equals);
    }
}
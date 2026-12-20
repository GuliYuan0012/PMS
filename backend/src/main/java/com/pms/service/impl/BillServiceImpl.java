package com.pms.service.impl;

import com.pms.common.BizException;
import com.pms.common.ErrorCode;
import com.pms.dto.response.BillResponse;
import com.pms.entity.Resident;
import com.pms.repository.BillRepository;
import com.pms.repository.ResidentRepository;
import com.pms.security.OwnershipChecker;
import com.pms.service.BillService;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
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
    private final JdbcTemplate jdbc;

    public BillServiceImpl(BillRepository billRepository,
                           ResidentRepository residentRepository,
                           OwnershipChecker ownershipChecker,
                           JdbcTemplate jdbc) {
        this.billRepository = billRepository;
        this.residentRepository = residentRepository;
        this.ownershipChecker = ownershipChecker;
        this.jdbc = jdbc;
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
        Map<Long, String> feeNames = new HashMap<>();
        jdbc.query("select id, name from fee_item", rs -> {
            feeNames.put(rs.getLong("id"), rs.getString("name"));
        });
        return billRepository.findByHouseIdInOrderByPeriodDesc(houseIds).stream()
                .filter(b -> status == null || status.isBlank() || status.equals(b.getStatus()))
                .map(b -> BillResponse.of(b, feeNames.get(b.getFeeItemId())))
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
        List<String> names = jdbc.query("select name from fee_item where id = ?",
                (rs, rowNum) -> rs.getString(1), bill.getFeeItemId());
        return BillResponse.of(bill, names.isEmpty() ? null : names.get(0));
    }

    private boolean hasAuthority(String code) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null) {
            return false;
        }
        return auth.getAuthorities().stream().map(GrantedAuthority::getAuthority).anyMatch(code::equals);
    }
}
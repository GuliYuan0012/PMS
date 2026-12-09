package com.pms.service;

import com.pms.dto.response.BillResponse;
import java.util.List;

/** 住户账单查询。 */
public interface BillService {

    /** 我的账单（只含本人有效房屋），status 为空表示全部。 */
    List<BillResponse> myBills(String status);

    /** 账单详情（带归属校验）。 */
    BillResponse detail(Long id);
}
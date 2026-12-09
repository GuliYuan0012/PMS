package com.pms.service;

import com.pms.dto.request.CreateRepairOrderRequest;
import com.pms.dto.request.UpdateRepairOrderRequest;
import com.pms.dto.response.PageResult;
import com.pms.dto.response.RepairOrderResponse;

public interface RepairOrderService {

    RepairOrderResponse create(CreateRepairOrderRequest request);

    RepairOrderResponse update(Long id, UpdateRepairOrderRequest request);

    RepairOrderResponse detail(Long id);

    /** 在办工单列表：只返回非终态（对应"只返回在售商品"）。 */
    PageResult<RepairOrderResponse> list(int page, int pageSize, String category, String keyword, String sort);

    /** 管理员待审列表（默认 PENDING）。 */
    PageResult<RepairOrderResponse> adminList(int page, int pageSize, String status, String category, String keyword);

    /** 审核通过：派单，PENDING → ASSIGNED。 */
    RepairOrderResponse approve(Long id, Long assigneeId);

    /** 审核驳回：PENDING → CLOSED，理由必填。 */
    RepairOrderResponse reject(Long id, String reason);

    /** 报修人撤销工单（仅待受理/已派单）。 */
    RepairOrderResponse cancel(Long id);
}
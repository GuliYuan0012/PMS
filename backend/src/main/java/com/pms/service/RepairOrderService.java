package com.pms.service;

import com.pms.dto.request.CreateRepairOrderRequest;
import com.pms.dto.request.UpdateRepairOrderRequest;
import com.pms.dto.response.PageResult;
import com.pms.dto.response.RepairOrderResponse;

public interface RepairOrderService {

    RepairOrderResponse create(CreateRepairOrderRequest request);

    /**
     * 巡检异常自动生成工单（走同一状态机入口：SUBMIT -> PENDING，写流转日志）。
     * 与住户报修不同，这里由员工/系统发起，不校验住户房屋归属。
     */
    RepairOrderResponse createFromInspection(Long houseId, String category, String description, Long operatorId);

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

    /** 当前用户已完成且未评价的工单（评价表单用）。 */
    java.util.List<com.pms.dto.response.RepairOrderResponse> reviewableOrders();

    /** 当前用户已完成且已评价的工单（住户端「已评价」展示）。 */
    java.util.List<com.pms.dto.response.RepairOrderResponse> reviewedOrders();
}

package com.pms.service;

import com.pms.dto.request.CreateReviewRequest;
import com.pms.dto.response.PageResult;
import com.pms.dto.response.ReviewResponse;

public interface ReviewService {

    /** 住户对自己已完成工单提交评价。 */
    ReviewResponse create(Long orderId, CreateReviewRequest request);

    /** 维修工的评价列表（公开）。 */
    PageResult<ReviewResponse> listByWorker(Long workerId, int page, int pageSize);
}
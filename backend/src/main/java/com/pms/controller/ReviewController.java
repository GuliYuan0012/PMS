package com.pms.controller;

import com.pms.security.DataScope;
import com.pms.common.ApiResponse;
import com.pms.dto.request.CreateReviewRequest;
import com.pms.dto.response.PageResult;
import com.pms.dto.response.ReviewResponse;
import com.pms.service.ReviewService;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 评价接口：提交评价（住户）+ 维修工评价列表（公开）。 */
@DataScope
@RestController
public class ReviewController {

    private final ReviewService reviewService;

    public ReviewController(ReviewService reviewService) {
        this.reviewService = reviewService;
    }

    @PostMapping("/api/repair-orders/{id}/reviews")
    @PreAuthorize("hasAuthority('review:create')")
    public ApiResponse<ReviewResponse> create(@PathVariable Long id,
                                              @Valid @RequestBody CreateReviewRequest request) {
        return ApiResponse.ok(reviewService.create(id, request));
    }

    /** 公开接口：不登录也能查看某维修工的评价。 */
    @GetMapping("/api/workers/{id}/reviews")
    @PreAuthorize("permitAll()")
    public ApiResponse<PageResult<ReviewResponse>> listByWorker(
            @PathVariable Long id,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        return ApiResponse.ok(reviewService.listByWorker(id, page, pageSize));
    }
}
package com.pms.controller;

import com.pms.security.DataScope;
import com.pms.common.ApiResponse;
import com.pms.dto.response.MyScoreResponse;
import com.pms.security.UserPrincipal;
import com.pms.service.SellerScoreService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 卖家自查信用分。 */
@DataScope
@RestController
@RequestMapping("/api/me")
public class MyScoreController {

    private final SellerScoreService scoreService;

    public MyScoreController(SellerScoreService scoreService) {
        this.scoreService = scoreService;
    }

    @GetMapping("/score")
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<MyScoreResponse> myScore(@AuthenticationPrincipal UserPrincipal principal) {
        return ApiResponse.ok(scoreService.myScore(principal.userId()));
    }
}
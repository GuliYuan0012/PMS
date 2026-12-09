package com.pms.dto.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** 提交评价：评分 1~5 的整数，内容 ≤200 字。 */
public record CreateReviewRequest(
        @NotNull(message = "评分不能为空")
        @Min(value = 1, message = "评分必须在 1~5 之间")
        @Max(value = 5, message = "评分必须在 1~5 之间")
        Integer rating,

        @Size(max = 200, message = "评价内容不能超过 200 字")
        String content
) {
}
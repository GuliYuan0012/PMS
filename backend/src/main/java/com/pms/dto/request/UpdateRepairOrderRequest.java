package com.pms.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** 修改工单（仅待受理状态可改）。 */
public record UpdateRepairOrderRequest(
        @NotBlank(message = "不能为空")
        @Pattern(regexp = "WATER|ELECTRIC|ELEVATOR|DOOR|PUBLIC|OTHER", message = "分类不合法")
        String category,
        @NotBlank(message = "不能为空")
        @Size(max = 500, message = "不能超过 500 字")
        String description,
        @Pattern(regexp = "NORMAL|EMERGENCY", message = "紧急程度只能是 NORMAL 或 EMERGENCY")
        String urgency
) {
}
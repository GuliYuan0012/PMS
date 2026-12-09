package com.pms.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** 新建报修工单（对应"新建商品草稿"）。 */
public record CreateRepairOrderRequest(
        @NotNull(message = "不能为空") Long houseId,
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
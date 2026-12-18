package com.pms.dto.request;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/** 小区新增/编辑入参。 */
public record ProjectRequest(
        @NotBlank(message = "小区名称不能为空") @Size(max = 50, message = "小区名称不能超过 50 字") String name,
        @NotBlank(message = "地址不能为空") @Size(max = 200) String address,
        @NotNull(message = "占地面积不能为空") @DecimalMin(value = "0.01", message = "占地面积必须大于 0") BigDecimal area,
        @NotNull @Min(value = 0, message = "楼栋数不能为负数") Integer buildingCount,
        @Size(max = 100) String propertyCompany,
        @Size(max = 50) String contactName,
        @Pattern(regexp = "^$|^1\\d{10}$", message = "联系电话格式不正确") String contactPhone,
        @Pattern(regexp = "ENABLED|DISABLED", message = "状态只能是 ENABLED 或 DISABLED") String status
) {
}
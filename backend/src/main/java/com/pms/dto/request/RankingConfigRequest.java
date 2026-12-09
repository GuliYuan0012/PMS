package com.pms.dto.request;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;

/** 五维权重；和必须为 1（服务端校验）。 */
public record RankingConfigRequest(
        @NotNull @DecimalMin("0") @DecimalMax("1") Double rating,
        @NotNull @DecimalMin("0") @DecimalMax("1") Double sample,
        @NotNull @DecimalMin("0") @DecimalMax("1") Double completion,
        @NotNull @DecimalMin("0") @DecimalMax("1") Double speed,
        @NotNull @DecimalMin("0") @DecimalMax("1") Double reputation
) {
}
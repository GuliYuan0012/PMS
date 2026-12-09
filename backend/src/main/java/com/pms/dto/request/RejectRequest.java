package com.pms.dto.request;

import jakarta.validation.constraints.Size;

/** 审核驳回：理由必填。 */
public record RejectRequest(
        @Size(max = 500, message = "不能超过 500 字")
        String reason
) {
}
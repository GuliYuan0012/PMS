package com.pms.dto.response;

import java.util.List;

/** 卖家自查的信用画像。 */
public record MyScoreResponse(
        double score,
        String level,
        List<Dimension> dimensions,
        String suggestion
) {
    public record Dimension(String key, String label, double value) {
    }
}
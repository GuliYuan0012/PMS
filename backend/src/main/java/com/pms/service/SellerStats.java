package com.pms.service;

/**
 * 卖家统计（纯数据）。
 *
 * @param weightedRatingSum 加权评分和（原始 1~5 分）
 * @param reviewCount       加权评价条数（新买家按 0.5 累加）
 * @param dealCount         有效成交单数
 * @param cancelCount       取消单数
 * @param reportCount       举报成立次数
 * @param avgCompletionHours 平均完工小时数，-1 表示无数据
 */
public record SellerStats(
        double weightedRatingSum,
        double reviewCount,
        int dealCount,
        int cancelCount,
        int reportCount,
        double avgCompletionHours
) {
    public double cancelRate() {
        int total = dealCount + cancelCount;
        return total <= 0 ? 0d : (double) cancelCount / total;
    }
}
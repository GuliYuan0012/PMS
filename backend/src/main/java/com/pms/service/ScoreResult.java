package com.pms.service;

import java.util.Map;

/**
 * 评分结果。
 *
 * @param score   0~100，保留 1 位小数
 * @param level   新手 / 良好 / 优秀 / 卓越
 * @param detail  各分项，便于前端展示"为什么是这个分"
 * @param penalty 本次扣分合计（取消率 + 举报）
 */
public record ScoreResult(double score, String level, Map<String, Object> detail, double penalty) {
}
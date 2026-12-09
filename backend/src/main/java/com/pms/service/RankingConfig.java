package com.pms.service;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 排名配置（纯值对象）。五维权重之和应为 1。
 */
public record RankingConfig(
        double wRating,
        double wSample,
        double wCompletion,
        double wSpeed,
        double wReputation,
        double priorMean,
        int priorCount,
        int sampleFull,
        double cancelFactor,
        double reportPenalty,
        double speedTargetHours
) {
    public static RankingConfig defaults() {
        return new RankingConfig(0.3, 0.2, 0.2, 0.15, 0.15, 3.5, 5, 20, 0.3, 5.0, 72);
    }

    public RankingConfig sanitized() {
        RankingConfig d = defaults();
        return new RankingConfig(
                wRating >= 0 ? wRating : d.wRating,
                wSample >= 0 ? wSample : d.wSample,
                wCompletion >= 0 ? wCompletion : d.wCompletion,
                wSpeed >= 0 ? wSpeed : d.wSpeed,
                wReputation >= 0 ? wReputation : d.wReputation,
                priorMean >= 1 && priorMean <= 5 ? priorMean : d.priorMean,
                priorCount >= 0 ? priorCount : d.priorCount,
                sampleFull > 0 ? sampleFull : d.sampleFull,
                cancelFactor >= 0 ? cancelFactor : d.cancelFactor,
                reportPenalty >= 0 ? reportPenalty : d.reportPenalty,
                speedTargetHours > 0 ? speedTargetHours : d.speedTargetHours);
    }

    public double weightSum() {
        return wRating + wSample + wCompletion + wSpeed + wReputation;
    }

    public Map<String, Object> toDetail() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("wRating", wRating);
        m.put("wSample", wSample);
        m.put("wCompletion", wCompletion);
        m.put("wSpeed", wSpeed);
        m.put("wReputation", wReputation);
        m.put("weightSum", weightSum());
        m.put("priorMean", priorMean);
        m.put("sampleFull", sampleFull);
        m.put("cancelFactor", cancelFactor);
        m.put("reportPenalty", reportPenalty);
        m.put("speedTargetHours", speedTargetHours);
        return m;
    }
}
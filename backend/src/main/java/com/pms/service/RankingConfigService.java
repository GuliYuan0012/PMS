package com.pms.service;

import com.pms.audit.Audit;
import com.pms.common.BizException;
import com.pms.security.OwnershipChecker;
import com.pms.common.ErrorCode;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 排名配置管理。 */
@Service
public class RankingConfigService {

    /** 五维权重的配置键。 */
    private static final String[] WEIGHT_KEYS = {
            "weight.dim.rating", "weight.dim.sample", "weight.dim.completion",
            "weight.dim.speed", "weight.dim.reputation"
    };
    private static final double EPS = 1e-6;

    private final JdbcTemplate jdbc;
    private final SellerScoreService scoreService;
    private final AuditLogService auditLogService;
    private final OwnershipChecker ownershipChecker;

    public RankingConfigService(JdbcTemplate jdbc, SellerScoreService scoreService,
                                AuditLogService auditLogService, OwnershipChecker ownershipChecker) {
        this.jdbc = jdbc;
        this.scoreService = scoreService;
        this.auditLogService = auditLogService;
        this.ownershipChecker = ownershipChecker;
    }

    /** 手动触发全量重算（运维/演示用）。 */
    @Audit(module = "ranking", action = "RANKING_RECALCULATE", target = "ranking_config", idParam = -2)
    public void recalculateAll() {
        scoreService.recalculateAll();
    }

    public Map<String, String> list() {
        Map<String, String> map = new LinkedHashMap<>();
        jdbc.query("SELECT config_key, config_value FROM ranking_config ORDER BY config_key",
                rs -> {
                    map.put(rs.getString("config_key"), rs.getString("config_value"));
                });
        return map;
    }

    /**
     * 更新五维权重：和必须为 1（容差 1e-6），写审计日志并触发全量重算。
     */
    @Transactional(rollbackFor = Exception.class)
    @Audit(module = "ranking", action = "RANKING_CONFIG_UPDATE", target = "ranking_config", idParam = -2)
    public Map<String, String> update(double[] weights, Long actorId) {
        double sum = 0;
        for (double w : weights) {
            if (!Double.isFinite(w) || w < 0 || w > 1) {
                throw new BizException(ErrorCode.PARAM_INVALID, "权重必须在 0~1 之间");
            }
            sum += w;
        }
        if (Math.abs(sum - 1.0) > EPS) {
            throw new BizException(ErrorCode.PARAM_INVALID, "五个权重之和必须等于 1，当前为 " + sum);
        }

        StringBuilder detail = new StringBuilder("{");
        for (int i = 0; i < WEIGHT_KEYS.length; i++) {
            jdbc.update("UPDATE ranking_config SET config_value = ?, updated_by = ?, updated_at = NOW() "
                    + "WHERE config_key = ?", String.valueOf(weights[i]), actorId, WEIGHT_KEYS[i]);
            if (i > 0) {
                detail.append(',');
            }
            detail.append('"').append(WEIGHT_KEYS[i]).append("\":").append(weights[i]);
        }
        detail.append('}');


        scoreService.recalculateAll();
        return list();
    }
}
package com.pms.service;

import com.pms.common.BizException;
import com.pms.common.ErrorCode;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 评价举报（最小版）：提交举报 + 管理员标记成立/不成立。
 * 标记成立时触发该卖家评分重算（被举报评价不再计入）。
 */
@Service
public class ReviewReportService {

    private final JdbcTemplate jdbc;
    private final SellerScoreService sellerScoreService;
    private final AuditLogService auditLogService;

    public ReviewReportService(JdbcTemplate jdbc, SellerScoreService sellerScoreService,
                               AuditLogService auditLogService) {
        this.jdbc = jdbc;
        this.sellerScoreService = sellerScoreService;
        this.auditLogService = auditLogService;
    }

    @Transactional(rollbackFor = Exception.class)
    public void submit(Long reviewId, Long reporterId, String reason) {
        if (reason == null || reason.isBlank()) {
            throw new BizException(ErrorCode.PARAM_REQUIRED, "举报理由不能为空");
        }
        Integer exists = jdbc.queryForObject("SELECT COUNT(*) FROM repair_review WHERE id = ?", Integer.class, reviewId);
        if (exists == null || exists == 0) {
            throw new BizException(ErrorCode.NOT_FOUND, "评价不存在");
        }
        try {
            jdbc.update("INSERT INTO review_reports (review_id, reporter_id, reason, status) VALUES (?, ?, ?, 'PENDING')",
                    reviewId, reporterId, reason);
        } catch (DataIntegrityViolationException ex) {
            throw new BizException(ErrorCode.STATE_CONFLICT, "你已举报过该评价");
        }
        Long reportId = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        auditLogService.record(reporterId, "REVIEW_REPORT_SUBMIT", "review_report:" + reportId, "review=" + reviewId);
    }

    /**
     * 处理举报。
     *
     * @param upheld true=成立，false=不成立
     */
    @Transactional(rollbackFor = Exception.class)
    public void adjudicate(Long reportId, boolean upheld, Long handledBy) {
        var rows = jdbc.queryForList(
                "SELECT review_id, status FROM review_reports WHERE id = ?", reportId);
        if (rows.isEmpty()) {
            throw new BizException(ErrorCode.NOT_FOUND, "举报不存在");
        }
        if (!"PENDING".equals(rows.get(0).get("status"))) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION, "该举报已处理");
        }
        long reviewId = ((Number) rows.get(0).get("review_id")).longValue();

        jdbc.update("UPDATE review_reports SET status = ?, handled_by = ?, handled_at = NOW() WHERE id = ?",
                upheld ? "UPHELD" : "REJECTED", handledBy, reportId);

        auditLogService.record(handledBy, "REVIEW_REPORT_ADJUDICATE", "review_report:" + reportId,
                "review=" + reviewId + ",result=" + (upheld ? "UPHELD" : "REJECTED"));
        if (upheld) {
            Long workerId = jdbc.queryForObject(
                    "SELECT worker_id FROM repair_review WHERE id = ?", Long.class, reviewId);
            if (workerId != null) {
                sellerScoreService.recalculate(workerId, "举报成立：评价不计入");
            }
        }
    }
}
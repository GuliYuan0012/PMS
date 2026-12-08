package com.pms.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** 账单（映射中的"商品"）。period 是 MySQL 关键字，需反引号转义。 */
@Entity
@Table(name = "bill")
public class Bill {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "house_id", nullable = false)
    private Long houseId;

    @Column(name = "fee_item_id", nullable = false)
    private Long feeItemId;

    @Column(name = "`period`", nullable = false, length = 7)
    private String period;

    @Column(name = "amount_fen", nullable = false)
    private Long amountFen;

    @Column(name = "paid_fen", nullable = false)
    private Long paidFen = 0L;

    @Column(name = "snapshot_area", nullable = false, precision = 10, scale = 2)
    private BigDecimal snapshotArea;

    @Column(name = "snapshot_price_fen", nullable = false)
    private Long snapshotPriceFen;

    @Column(name = "due_date", nullable = false)
    private LocalDate dueDate;

    @Column(name = "status", nullable = false, length = 20)
    private String status = "DRAFT";

    @Column(name = "created_at", nullable = false, insertable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false, insertable = false, updatable = false)
    private LocalDateTime updatedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getHouseId() { return houseId; }
    public void setHouseId(Long houseId) { this.houseId = houseId; }
    public Long getFeeItemId() { return feeItemId; }
    public void setFeeItemId(Long feeItemId) { this.feeItemId = feeItemId; }
    public String getPeriod() { return period; }
    public void setPeriod(String period) { this.period = period; }
    public Long getAmountFen() { return amountFen; }
    public void setAmountFen(Long amountFen) { this.amountFen = amountFen; }
    public Long getPaidFen() { return paidFen; }
    public void setPaidFen(Long paidFen) { this.paidFen = paidFen; }
    public BigDecimal getSnapshotArea() { return snapshotArea; }
    public void setSnapshotArea(BigDecimal snapshotArea) { this.snapshotArea = snapshotArea; }
    public Long getSnapshotPriceFen() { return snapshotPriceFen; }
    public void setSnapshotPriceFen(Long snapshotPriceFen) { this.snapshotPriceFen = snapshotPriceFen; }
    public LocalDate getDueDate() { return dueDate; }
    public void setDueDate(LocalDate dueDate) { this.dueDate = dueDate; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
}
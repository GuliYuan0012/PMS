package com.pms.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 房屋（house）：楼栋 + 单元 + 房号的唯一组合。
 */
@Entity
@Table(name = "house")
public class House {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 所属小区（project.id），用于按小区做数据范围过滤 */
    @Column(name = "project_id")
    private Long projectId;

    @Column(name = "building_no", nullable = false, length = 20)
    private String buildingNo;

    @Column(name = "unit_no", nullable = false, length = 20)
    private String unitNo;

    @Column(name = "room_no", nullable = false, length = 20)
    private String roomNo;

    /** 建筑面积（㎡），计费基数；不是金额，允许小数 */
    @Column(name = "area", nullable = false, precision = 10, scale = 2)
    private BigDecimal area;

    /** NORMAL / VACANT / DISABLED */
    @Column(name = "status", nullable = false, length = 20)
    private String status = "NORMAL";

    @Column(name = "created_at", nullable = false, insertable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false, insertable = false, updatable = false)
    private LocalDateTime updatedAt;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getBuildingNo() {
        return buildingNo;
    }

    public void setBuildingNo(String buildingNo) {
        this.buildingNo = buildingNo;
    }

    public String getUnitNo() {
        return unitNo;
    }

    public void setUnitNo(String unitNo) {
        this.unitNo = unitNo;
    }

    public String getRoomNo() {
        return roomNo;
    }

    public void setRoomNo(String roomNo) {
        this.roomNo = roomNo;
    }

    public BigDecimal getArea() {
        return area;
    }

    public void setArea(BigDecimal area) {
        this.area = area;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }
}

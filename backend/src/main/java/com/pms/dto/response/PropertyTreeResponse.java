package com.pms.dto.response;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/** 房产层级树形 VO：小区 → 楼栋 → 单元 → 房间。 */
public record PropertyTreeResponse(
        Long projectId,
        String projectName,
        String address,
        String status,
        List<BuildingNode> buildings
) {
    public record BuildingNode(
            Long buildingId,
            String name,
            Integer floorCount,
            Integer unitCount,
            List<UnitNode> units
    ) {
    }

    public record UnitNode(
            Long unitId,
            String name,
            List<RoomNode> rooms
    ) {
    }

    public record RoomNode(
            Long roomId,
            String roomNo,
            BigDecimal area,
            String layout,
            String roomType,
            String status
    ) {
    }

    public static List<RoomNode> emptyRooms() {
        return new ArrayList<>();
    }
}
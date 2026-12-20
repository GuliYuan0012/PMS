package com.pms.controller;

import com.pms.security.DataScope;
import com.pms.audit.Audit;
import com.pms.common.ApiResponse;
import com.pms.dto.response.PropertyTreeResponse;
import com.pms.service.PropertyStructureService;
import com.pms.dto.response.PropertyTreeResponse.BuildingNode;
import com.pms.dto.response.PropertyTreeResponse.RoomNode;
import com.pms.dto.response.PropertyTreeResponse.UnitNode;
import com.pms.service.RoomImportService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** 房产层级：小区 → 楼栋 → 单元 → 房间。 */
@DataScope
@RestController
@RequestMapping("/api/admin/properties")
public class PropertyStructureController {

    private final PropertyStructureService service;
    private final RoomImportService importService;

    public PropertyStructureController(PropertyStructureService service, RoomImportService importService) {
        this.service = service;
        this.importService = importService;
    }

    public record BuildingRequest(@NotNull Long projectId, @NotBlank String name,
                                  @Min(0) Integer floorCount, @Min(0) Integer unitCount) {
    }

    public record BuildingUpdateRequest(@NotBlank String name, @Min(0) Integer floorCount,
                                        @Min(0) Integer unitCount) {
    }

    public record RoomRequest(@NotNull Long unitId, @NotBlank String roomNo,
                              @NotNull @DecimalMin("0.01") BigDecimal area, String layout,
                              String roomType, String status) {
    }

    public record RoomUpdateRequest(@NotBlank String roomNo, @NotNull @DecimalMin("0.01") BigDecimal area,
                                    String layout, String roomType, String status) {
    }

    @GetMapping("/tree")
    @PreAuthorize("hasAuthority('house:read')")
    public ApiResponse<List<PropertyTreeResponse>> tree(@RequestParam(required = false) Long projectId) {
        return ApiResponse.ok(service.tree(projectId));
    }

    @PostMapping("/buildings")
    @PreAuthorize("hasAuthority('house:manage')")
    public ApiResponse<BuildingNode> createBuilding(@Valid @RequestBody BuildingRequest request) {
        return ApiResponse.ok(service.createBuilding(request.projectId(), request.name(),
                request.floorCount(), request.unitCount()));
    }

    @PutMapping("/buildings/{id}")
    @PreAuthorize("hasAuthority('house:manage')")
    public ApiResponse<BuildingNode> updateBuilding(@PathVariable Long id, @Valid @RequestBody BuildingUpdateRequest request) {
        return ApiResponse.ok(service.updateBuilding(id, request.name(), request.floorCount(), request.unitCount()));
    }

    @DeleteMapping("/buildings/{id}")
    @PreAuthorize("hasAuthority('house:manage')")
    public ApiResponse<Map<String, Object>> deleteBuilding(@PathVariable Long id) {
        service.deleteBuilding(id);
        return ApiResponse.ok(Map.of("deleted", true));
    }

    public record UnitRequest(@NotNull Long buildingId, @NotBlank String name) {
    }

    @PostMapping("/units")
    @PreAuthorize("hasAuthority('house:manage')")
    public ApiResponse<UnitNode> createUnit(@Valid @RequestBody UnitRequest request) {
        return ApiResponse.ok(service.createUnit(request.buildingId(), request.name()));
    }

    @DeleteMapping("/units/{id}")
    @PreAuthorize("hasAuthority('house:manage')")
    public ApiResponse<Map<String, Object>> deleteUnit(@PathVariable Long id) {
        service.deleteUnit(id);
        return ApiResponse.ok(Map.of("deleted", true));
    }

    @GetMapping("/units/{id}/rooms")
    @PreAuthorize("hasAuthority('house:read')")
    public ApiResponse<Map<String, Object>> rooms(@PathVariable Long id,
                                                  @RequestParam(defaultValue = "1") int page,
                                                  @RequestParam(defaultValue = "10") int pageSize) {
        return ApiResponse.ok(service.rooms(id, page, pageSize));
    }

    @PostMapping("/rooms")
    @PreAuthorize("hasAuthority('house:manage')")
    public ApiResponse<RoomNode> createRoom(@Valid @RequestBody RoomRequest request) {
        return ApiResponse.ok(service.createRoom(request.unitId(), request.roomNo(), request.area(),
                request.layout(), request.roomType(), request.status()));
    }

    @PutMapping("/rooms/{id}")
    @PreAuthorize("hasAuthority('house:manage')")
    public ApiResponse<RoomNode> updateRoom(@PathVariable Long id, @Valid @RequestBody RoomUpdateRequest request) {
        return ApiResponse.ok(service.updateRoom(id, request.roomNo(), request.area(),
                request.layout(), request.roomType(), request.status()));
    }

    @DeleteMapping("/rooms/{id}")
    @PreAuthorize("hasAuthority('house:manage')")
    public ApiResponse<Map<String, Object>> deleteRoom(@PathVariable Long id) {
        service.deleteRoom(id);
        return ApiResponse.ok(Map.of("deleted", true));
    }

    /** 房间批量导入（Excel）。 */
    @PostMapping("/rooms/import")
    @PreAuthorize("hasAuthority('house:manage')")
    @Audit(module = "property", action = "ROOM_IMPORT", target = "unit", idParam = 0)
    public ApiResponse<Map<String, Object>> importRooms(@RequestParam Long unitId,
                                                        @RequestParam("file") MultipartFile file) {
        return ApiResponse.ok(importService.importRooms(unitId, file));
    }

    /** 下载房间导入模板。 */
    @GetMapping("/rooms/template")
    @PreAuthorize("hasAuthority('house:read')")
    public ResponseEntity<byte[]> template() {
        byte[] bytes = importService.buildTemplate();
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=room-import-template.xlsx")
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .body(bytes);
    }
}
package com.pms.controller;

import com.pms.security.DataScope;
import com.pms.common.ApiResponse;
import com.pms.security.UserPrincipal;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 住户名下房屋（用于访客预约选择被访房屋）。 */
@DataScope
@RestController
@RequestMapping("/api/houses")
public class MyHouseController {

    private final JdbcTemplate jdbc;

    public MyHouseController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** 当前住户有效关系下的房屋列表。 */
    @GetMapping("/my")
    @PreAuthorize("hasAuthority('house:read') or hasAuthority('house:bind')")
    public ApiResponse<List<Map<String, Object>>> myHouses(@AuthenticationPrincipal UserPrincipal principal) {
        return ApiResponse.ok(jdbc.queryForList(
                "select h.id, h.building_no, h.unit_no, h.room_no, h.area, h.status, r.role "
                        + "from resident r join house h on h.id = r.house_id "
                        + "where r.user_id = ? and r.status = 'ACTIVE' order by h.id", principal.userId()));
    }
}
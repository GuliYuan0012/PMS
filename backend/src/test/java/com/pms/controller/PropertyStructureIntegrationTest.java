package com.pms.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.pms.security.JwtTokenProvider;
import java.nio.charset.StandardCharsets;
import org.springframework.mock.web.MockMultipartFile;
import com.pms.security.UserPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

/** 房产结构（小区→楼栋→单元→房间）集成：正常、边界、越权、重复删除幂等（独立 fixture 134xx）。 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@TestPropertySource(properties = "app.upload-dir=target/test-uploads")
class PropertyStructureIntegrationTest {

    private static final long PROJECT = 13401L;
    private static final long OTHER_PROJECT = 13402L;
    private static final long STAFF = 13405L;
    private static final long ADMIN = 13406L;
    private static final long RESIDENT = 13411L;

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenProvider tokenProvider;
    @Autowired private JdbcTemplate jdbc;

    private String staffToken;
    private String adminToken;
    private String residentToken;

    @BeforeEach
    void setUp() {
        jdbc.update("INSERT IGNORE INTO permissions (code, module, action, description) VALUES "
                + "('house:read','house','read','查看房产'),('house:manage','house','manage','维护房产')");
        jdbc.update("INSERT IGNORE INTO role_permissions (role, permission_code) VALUES "
                + "('STAFF','house:read'),('STAFF','house:manage'),('ADMIN','house:read'),('ADMIN','house:manage')");
        jdbc.update("INSERT IGNORE INTO project (id, name, address, area, building_count, status) VALUES "
                + "(13401,'房产结构小区','结构路',1000,1,'ENABLED'), (13402,'房产结构他区','结构路2',1000,1,'ENABLED')");
        jdbc.update("INSERT IGNORE INTO sys_user (id, phone, password, real_name, user_type, staff_role, status, project_id, created_at) VALUES "
                + "(?, '13900013405', 'x', '房产结构员工', 'STAFF', 'MANAGER', 'ACTIVE', ?, NOW()), "
                + "(?, '13900013406', 'x', '房产结构超管', 'ADMIN', NULL, 'ACTIVE', NULL, NOW()), "
                + "(?, '13900013411', 'x', '房产结构住户', 'RESIDENT', NULL, 'ACTIVE', NULL, NOW())",
                STAFF, PROJECT, ADMIN, RESIDENT);
        staffToken = bearer(STAFF, "STAFF", "MANAGER");
        adminToken = bearer(ADMIN, "ADMIN", null);
        residentToken = bearer(RESIDENT, "RESIDENT", null);
    }

    private String bearer(long id, String role, String staffRole) {
        return "Bearer " + tokenProvider.createToken(new UserPrincipal(id, "1390000" + id, role, staffRole));
    }

    private long createBuilding(String token, long projectId, String name) throws Exception {
        MvcResult r = mockMvc.perform(post("/api/admin/properties/buildings").header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"projectId\":" + projectId + ",\"name\":\"" + name
                                + "\",\"floorCount\":2,\"unitCount\":1}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        return Long.parseLong(r.getResponse().getContentAsString().replaceAll(".*\"buildingId\":(\\d+).*", "$1"));
    }

    private long createUnit(String token, long buildingId, String name) throws Exception {
        MvcResult r = mockMvc.perform(post("/api/admin/properties/units").header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"buildingId\":" + buildingId + ",\"name\":\"" + name + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        return Long.parseLong(r.getResponse().getContentAsString().replaceAll(".*\"unitId\":(\\d+).*", "$1"));
    }

    private String roomJson(long unitId, String roomNo, String roomType, String roomStatus) {
        return "{\"unitId\":" + unitId + ",\"roomNo\":\"" + roomNo + "\",\"area\":88.5,"
                + "\"layout\":\"2室1厅\",\"roomType\":\"" + roomType + "\",\"status\":\"" + roomStatus + "\"}";
    }

    @Test
    @DisplayName("导入：伪造 .xlsx 被魔数校验拒绝（42201）")
    void importRejectsFakeExcel() throws Exception {
        long buildingId = createBuilding(staffToken, PROJECT, "导入校验栋");
        long unitId = createUnit(staffToken, buildingId, "2单元");
        MockMultipartFile fake = new MockMultipartFile("file", "fake.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                "not-an-excel".getBytes(StandardCharsets.UTF_8));
        mockMvc.perform(multipart("/api/admin/properties/rooms/import").file(fake)
                        .param("unitId", String.valueOf(unitId)).header("Authorization", staffToken))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(42201));
    }

    @Test
    @DisplayName("正常：楼栋→单元→房间创建/查询/更新/删除，树与分页返回结构")
    void crudFlow() throws Exception {
        long buildingId = createBuilding(staffToken, PROJECT, "结构测试栋");
        long unitId = createUnit(staffToken, buildingId, "2单元");
        MvcResult room = mockMvc.perform(post("/api/admin/properties/rooms").header("Authorization", staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(roomJson(unitId, "101", "RESIDENTIAL", "VACANT")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.roomNo").value("101"))
                .andReturn();
        long roomId = Long.parseLong(room.getResponse().getContentAsString().replaceAll(".*\"roomId\":(\\d+).*", "$1"));

        mockMvc.perform(get("/api/admin/properties/tree").param("projectId", String.valueOf(PROJECT))
                        .header("Authorization", staffToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data[0].projectId").value(PROJECT));
        mockMvc.perform(get("/api/admin/properties/units/" + unitId + "/rooms")
                        .header("Authorization", staffToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1));

        mockMvc.perform(put("/api/admin/properties/rooms/" + roomId).header("Authorization", staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"roomNo\":\"102\",\"area\":96.5,\"layout\":\"3室\","
                                + "\"roomType\":\"RESIDENTIAL\",\"status\":\"OCCUPIED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.roomNo").value("102"));

        mockMvc.perform(delete("/api/admin/properties/rooms/" + roomId).header("Authorization", staffToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
        mockMvc.perform(delete("/api/admin/properties/units/" + unitId).header("Authorization", staffToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
        mockMvc.perform(delete("/api/admin/properties/buildings/" + buildingId).header("Authorization", staffToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
    }

    @Test
    @DisplayName("边界：同名楼栋/同名房间 40901；非法类型/面积 40001；有房间时删楼栋 42201；重复删除 40401")
    void boundaryCodes() throws Exception {
        long buildingId = createBuilding(staffToken, PROJECT, "边界栋");
        mockMvc.perform(post("/api/admin/properties/buildings").header("Authorization", staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"projectId\":" + PROJECT + ",\"name\":\"边界栋\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40901));

        long unitId = createUnit(staffToken, buildingId, "2单元");
        mockMvc.perform(post("/api/admin/properties/rooms").header("Authorization", staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(roomJson(unitId, "201", "BAD_TYPE", "VACANT")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
        mockMvc.perform(post("/api/admin/properties/rooms").header("Authorization", staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"unitId\":" + unitId + ",\"roomNo\":\"201\",\"area\":0,"
                                + "\"roomType\":\"RESIDENTIAL\",\"status\":\"VACANT\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));

        mockMvc.perform(post("/api/admin/properties/rooms").header("Authorization", staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(roomJson(unitId, "201", "RESIDENTIAL", "VACANT")))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/admin/properties/rooms").header("Authorization", staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(roomJson(unitId, "201", "RESIDENTIAL", "VACANT")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40901));
        mockMvc.perform(delete("/api/admin/properties/buildings/" + buildingId)
                        .header("Authorization", staffToken))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(42201));
        mockMvc.perform(delete("/api/admin/properties/rooms/999999").header("Authorization", staffToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40401));
    }

    @Test
    @DisplayName("越权与幂等：住户无 house:manage → 403/1003；员工跨小区创建 → 403/1003；重复删除已删房间 → 40401")
    void forbiddenAndIdempotentDelete() throws Exception {
        mockMvc.perform(post("/api/admin/properties/buildings").header("Authorization", residentToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"projectId\":" + PROJECT + ",\"name\":\"住户楼\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));
        mockMvc.perform(post("/api/admin/properties/buildings").header("Authorization", staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"projectId\":" + OTHER_PROJECT + ",\"name\":\"跨区楼\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));

        long buildingId = createBuilding(adminToken, PROJECT, "幂等栋");
        long unitId = createUnit(adminToken, buildingId, "2单元");
        MvcResult room = mockMvc.perform(post("/api/admin/properties/rooms").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(roomJson(unitId, "301", "RESIDENTIAL", "VACANT")))
                .andExpect(status().isOk()).andReturn();
        long roomId = Long.parseLong(room.getResponse().getContentAsString().replaceAll(".*\"roomId\":(\\d+).*", "$1"));
        mockMvc.perform(delete("/api/admin/properties/rooms/" + roomId).header("Authorization", adminToken))
                .andExpect(status().isOk());
        mockMvc.perform(delete("/api/admin/properties/rooms/" + roomId).header("Authorization", adminToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40401));
    }
}

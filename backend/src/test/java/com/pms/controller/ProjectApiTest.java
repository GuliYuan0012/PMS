package com.pms.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.pms.security.JwtTokenProvider;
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
import org.springframework.transaction.annotation.Transactional;

/** 小区（项目）管理：新增、重名校验、编辑、软删除校验、分页筛选、越权。 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@TestPropertySource(properties = "app.upload-dir=target/test-uploads")
class ProjectApiTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenProvider tokenProvider;
    @Autowired private JdbcTemplate jdbc;

    private String admin;
    private String resident;

    @BeforeEach
    void setUp() {
        jdbc.update("INSERT IGNORE INTO permissions (code, module, action, description) VALUES "
                + "('project:read','project','read','查看小区'),('project:manage','project','manage','管理小区')");
        jdbc.update("INSERT IGNORE INTO role_permissions (role, permission_code) VALUES "
                + "('ADMIN','project:read'),('ADMIN','project:manage')");
        admin = "Bearer " + tokenProvider.createToken(new UserPrincipal(9060L, "13900009060", "ADMIN", null));
        resident = "Bearer " + tokenProvider.createToken(new UserPrincipal(9061L, "13900009061", "RESIDENT", null));
    }

    private static final String BODY = """
            {"name":"绿城花园","address":"昆明市五华区","area":25000.5,"buildingCount":8,
             "propertyCompany":"绿城物业","contactName":"张经理","contactPhone":"13800138000","status":"ENABLED"}
            """;

    @Test
    @DisplayName("新增小区成功，重复名称返回 409 / 40902")
    void createAndDuplicate() throws Exception {
        mockMvc.perform(post("/api/admin/projects").header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("绿城花园"));

        mockMvc.perform(post("/api/admin/projects").header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40902));
    }

    @Test
    @DisplayName("编辑小区成功")
    void updateOk() throws Exception {
        mockMvc.perform(post("/api/admin/projects").header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isOk());
        Long id = jdbc.queryForObject("select id from project where name = '绿城花园'", Long.class);

        String changed = BODY.replace("绿城花园", "绿城花园二期").replace("\"ENABLED\"", "\"DISABLED\"");
        mockMvc.perform(put("/api/admin/projects/" + id).header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON).content(changed))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("绿城花园二期"))
                .andExpect(jsonPath("$.data.status").value("DISABLED"));
    }

    @Test
    @DisplayName("有关联楼栋的小区禁止删除 → 422 / 42201")
    void deleteWithBuildingsRejected() throws Exception {
        jdbc.update("INSERT INTO project (id, name, address, area, building_count, status) "
                + "VALUES (9101,'带楼栋小区','测试地址',1000,1,'ENABLED')");
        jdbc.update("INSERT IGNORE INTO house (id, project_id, building_no, unit_no, room_no, area, status) "
                + "VALUES (9101, 9101, 'A', '1', '101', 90, 'NORMAL')");

        mockMvc.perform(delete("/api/admin/projects/9101").header("Authorization", admin))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(42201));
    }

    @Test
    @DisplayName("无关联楼栋的小区可软删除，之后列表查不到")
    void softDeleteOk() throws Exception {
        mockMvc.perform(post("/api/admin/projects").header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isOk());
        Long id = jdbc.queryForObject("select id from project where name = '绿城花园'", Long.class);

        mockMvc.perform(delete("/api/admin/projects/" + id).header("Authorization", admin))
                .andExpect(status().isOk());

        Integer deleted = jdbc.queryForObject("select deleted from project where id = ?", Integer.class, id);
        org.assertj.core.api.Assertions.assertThat(deleted).isEqualTo(1);

        mockMvc.perform(get("/api/admin/projects?keyword=绿城").header("Authorization", admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(0));
    }

    @Test
    @DisplayName("分页查询支持名称模糊与状态筛选")
    void searchAndFilter() throws Exception {
        mockMvc.perform(post("/api/admin/projects").header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/admin/projects?keyword=绿城&status=ENABLED&page=1&pageSize=10")
                        .header("Authorization", admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.list[0].name").value("绿城花园"));

        mockMvc.perform(get("/api/admin/projects?status=DISABLED").header("Authorization", admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(0));
    }

    @Test
    @DisplayName("住户访问小区管理 → 403 / 1003")
    void residentForbidden() throws Exception {
        mockMvc.perform(get("/api/admin/projects").header("Authorization", resident))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));
    }
}
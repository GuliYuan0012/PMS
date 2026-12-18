package com.pms.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.pms.repository.RolePermissionRepository;
import com.pms.security.JwtTokenProvider;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * 健康检查接口的 Web 层测试。
 *
 * <p>用 {@code @WebMvcTest} 只加载 MVC 切片，不启动数据库，
 * 因此即使本机还没建库也能跑通。
 */
@WebMvcTest(controllers = HealthController.class)
@AutoConfigureMockMvc(addFilters = false)
class HealthControllerTest {

    @Autowired
    private MockMvc mockMvc;

    // JwtAuthenticationFilter 是 Filter 组件，MVC 切片会加载它，需提供其依赖的替身
    @MockitoBean
    private JwtTokenProvider jwtTokenProvider;

    @MockitoBean
    private com.pms.security.UserStatusCache userStatusCache;

    @MockitoBean
    private RolePermissionRepository rolePermissionRepository;

    @Test
    @DisplayName("GET /api/health 返回 code=0、status=up 与 ISO-8601 时间")
    void healthReturnsUp() throws Exception {
        mockMvc.perform(get("/api/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.message").value("ok"))
                .andExpect(jsonPath("$.data.status").value("up"))
                .andExpect(jsonPath("$.data.time").isNotEmpty());
    }
}

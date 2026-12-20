package com.pms.controller;

import com.pms.security.DataScope;
import com.pms.common.ApiResponse;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 健康检查：用于确认服务进程存活，不依赖数据库。
 *
 * <p>返回示例：
 * <pre>{"code":200,"message":"ok","data":{"status":"up","time":"2026-12-08T21:30:00+08:00"}}</pre>
 */
@DataScope
@RestController
@RequestMapping("/api/health")
public class HealthController {

    private static final DateTimeFormatter ISO = DateTimeFormatter.ISO_OFFSET_DATE_TIME;

    @GetMapping
    public ApiResponse<Map<String, Object>> health() {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("status", "up");
        data.put("time", OffsetDateTime.now().format(ISO));
        return ApiResponse.ok(data);
    }
}

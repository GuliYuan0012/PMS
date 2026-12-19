package com.pms.controller;

import com.pms.common.ApiResponse;
import com.pms.service.AttachmentService;
import java.util.List;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** 统一附件接口：上传、按业务查询、软删除；管理端手动触发孤儿清理。 */
@RestController
@RequestMapping("/api")
public class AttachmentController {

    private final AttachmentService service;

    public AttachmentController(AttachmentService service) {
        this.service = service;
    }

    @PostMapping("/attachments")
    @PreAuthorize("hasAuthority('attachment:upload')")
    public ApiResponse<Map<String, Object>> upload(@RequestParam("file") MultipartFile file,
                                                   @RequestParam("bizType") String bizType,
                                                   @RequestParam("bizId") Long bizId) {
        return ApiResponse.ok(service.upload(file, bizType, bizId));
    }

    @GetMapping("/attachments")
    @PreAuthorize("hasAuthority('attachment:read')")
    public ApiResponse<List<Map<String, Object>>> list(@RequestParam String bizType,
                                                       @RequestParam Long bizId) {
        return ApiResponse.ok(service.list(bizType, bizId));
    }

    @DeleteMapping("/attachments/{id}")
    @PreAuthorize("hasAuthority('attachment:upload') or hasAuthority('attachment:manage')")
    public ApiResponse<Map<String, Object>> delete(@PathVariable Long id) {
        service.delete(id);
        return ApiResponse.ok(Map.of("deleted", true));
    }

    /** 手动触发孤儿文件清理（定时任务同逻辑）。 */
    @PostMapping("/admin/attachments/cleanup")
    @PreAuthorize("hasAuthority('attachment:manage')")
    public ApiResponse<Map<String, Object>> cleanup() {
        return ApiResponse.ok(service.cleanup());
    }
}

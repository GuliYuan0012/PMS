package com.pms.controller;

import com.pms.security.DataScope;
import com.pms.common.ApiResponse;
import com.pms.service.FileService;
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

/** 统一附件接口：上传、按业务查询、软删除；管理端手动触发孤儿清理（全部委托 FileService）。 */
@DataScope
@RestController
@RequestMapping("/api")
public class AttachmentController {

    private final FileService fileService;

    public AttachmentController(FileService fileService) {
        this.fileService = fileService;
    }

    @PostMapping("/attachments")
    @PreAuthorize("hasAuthority('attachment:upload')")
    public ApiResponse<Map<String, Object>> upload(@RequestParam("file") MultipartFile file,
                                                   @RequestParam("bizType") String bizType,
                                                   @RequestParam("bizId") Long bizId) {
        return ApiResponse.ok(fileService.upload(file, bizType, bizId));
    }

    @GetMapping("/attachments")
    @PreAuthorize("hasAuthority('attachment:read')")
    public ApiResponse<List<Map<String, Object>>> list(@RequestParam String bizType,
                                                       @RequestParam Long bizId) {
        return ApiResponse.ok(fileService.list(bizType, bizId));
    }

    @DeleteMapping("/attachments/{id}")
    @PreAuthorize("hasAuthority('attachment:upload') or hasAuthority('attachment:manage')")
    public ApiResponse<Map<String, Object>> delete(@PathVariable Long id) {
        fileService.delete(id);
        return ApiResponse.ok(Map.of("deleted", true));
    }

    /** 手动触发孤儿文件清理（与 FileService 定时任务同一逻辑）。 */
    @PostMapping("/admin/attachments/cleanup")
    @PreAuthorize("hasAuthority('attachment:manage')")
    public ApiResponse<Map<String, Object>> cleanup() {
        return ApiResponse.ok(fileService.cleanup());
    }
}

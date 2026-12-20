package com.pms.controller;

import com.pms.security.DataScope;
import com.pms.audit.Audit;
import com.pms.common.ApiResponse;
import com.pms.dto.response.UploadResponse;
import com.pms.service.FileService;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * 旧图片上传接口（兼容层）：保留路径并转发到 {@link FileService}。
 *
 * @deprecated 请使用 {@code POST /api/attachments}（FileService，写 attachment 表）。
 *             本接口传 businessType + businessId 时会走统一上传；不传时仅落盘并返回 URL（旧行为）。
 */
@Deprecated
@DataScope
@RestController
@RequestMapping("/api/uploads")
public class UploadController {

    private final FileService fileService;

    public UploadController(FileService fileService) {
        this.fileService = fileService;
    }

    /**
     * @deprecated 统一上传入口为 {@code POST /api/attachments}（FileService.upload）。
     */
    @Deprecated
    @Audit(module = "attachment", action = "UPLOAD_IMAGE", target = "upload", idParam = -2)
    @PostMapping("/image")
    @PreAuthorize("hasAuthority('attachment:upload') or hasAuthority('order:submit') "
            + "or hasAuthority('inspection:manage') or hasAuthority('lease:manage')")
    public ApiResponse<UploadResponse> uploadImage(@RequestParam("file") MultipartFile file,
                                                   @RequestParam(required = false) String businessType,
                                                   @RequestParam(required = false) Long businessId) {
        if (businessId != null) {
            // 转发到统一入口（校验/落盘/附件行/审计均在 FileService）
            Map<String, Object> att = fileService.upload(file, businessType, businessId);
            return ApiResponse.ok(new UploadResponse(
                    String.valueOf(att.get("file_path")),
                    String.valueOf(att.get("file_name")),
                    att.get("size_bytes") == null ? 0L : ((Number) att.get("size_bytes")).longValue(),
                    att.get("content_type") == null ? null : String.valueOf(att.get("content_type"))));
        }
        FileService.SavedFile saved = fileService.uploadLegacy(file, businessType);
        return ApiResponse.ok(new UploadResponse(saved.url(), saved.fileName(), saved.size(), saved.contentType()));
    }
}

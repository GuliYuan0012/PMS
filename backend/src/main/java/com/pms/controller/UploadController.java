package com.pms.controller;

import com.pms.common.ApiResponse;
import com.pms.dto.response.UploadResponse;
import com.pms.service.FileStorageService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** 图片上传：jpg / png / webp，单张 ≤ 2MB。 */
@RestController
@RequestMapping("/api/uploads")
public class UploadController {

    private final FileStorageService storageService;

    public UploadController(FileStorageService storageService) {
        this.storageService = storageService;
    }

    @PostMapping("/image")
    @PreAuthorize("hasAuthority('order:submit') or hasAuthority('inspection:manage') or hasAuthority('lease:manage')")
    public ApiResponse<UploadResponse> uploadImage(@RequestParam("file") MultipartFile file) {
        FileStorageService.SavedFile saved = storageService.save(file);
        return ApiResponse.ok(new UploadResponse(saved.url(), saved.fileName(), saved.size(), saved.contentType()));
    }
}
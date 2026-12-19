package com.pms.service;

import java.nio.file.Path;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

/**
 * @deprecated 统一上传已迁移到 {@link FileService}；本类仅保留旧调用兼容（转发，不做任何校验）。
 */
@Deprecated
@Service
public class FileStorageService {

    private final FileService fileService;

    public FileStorageService(FileService fileService) {
        this.fileService = fileService;
    }

    /** @deprecated 请使用 {@link FileService#upload}（会写 attachment 表）。 */
    @Deprecated
    public SavedFile save(MultipartFile file) {
        FileService.SavedFile saved = fileService.uploadLegacy(file, "REPAIR_ORDER");
        return new SavedFile(saved.url(), saved.fileName(), saved.size(), saved.contentType());
    }

    /** @deprecated 请使用 {@link FileService#root()}。 */
    @Deprecated
    public Path root() {
        return fileService.root();
    }

    /** 旧上传返回结构（兼容）。 */
    public record SavedFile(String url, String fileName, long size, String contentType) {
    }
}

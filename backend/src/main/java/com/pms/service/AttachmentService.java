package com.pms.service;

import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

/**
 * @deprecated 统一附件能力已迁移到 {@link FileService}；本类仅保留旧 Bean 调用兼容（全部转发）。
 */
@Deprecated
@Service
public class AttachmentService {

    private final FileService fileService;

    public AttachmentService(FileService fileService) {
        this.fileService = fileService;
    }

    /** @deprecated 使用 {@link FileService#upload(MultipartFile, String, Long)}。 */
    @Deprecated
    public Map<String, Object> upload(MultipartFile file, String bizType, Long bizId) {
        return fileService.upload(file, bizType, bizId);
    }

    /** @deprecated 使用 {@link FileService#detail(Long)}。 */
    @Deprecated
    public Map<String, Object> detail(Long id) {
        return fileService.detail(id);
    }

    /** @deprecated 使用 {@link FileService#list(String, Long)}。 */
    @Deprecated
    public List<Map<String, Object>> list(String bizType, Long bizId) {
        return fileService.list(bizType, bizId);
    }

    /** @deprecated 使用 {@link FileService#delete(Long)}。 */
    @Deprecated
    public void delete(Long id) {
        fileService.delete(id);
    }

    /** @deprecated 使用 {@link FileService#cleanup()}；调度只保留在 {@link FileService}。 */
    @Deprecated
    public Map<String, Object> cleanup() {
        return fileService.cleanup();
    }
}

package com.pms.service;

import com.pms.common.BizException;
import com.pms.common.ErrorCode;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

/**
 * 图片存储：后缀白名单 + 文件头魔数双重校验，UUID 重命名，落本地目录。
 */
@Service
public class FileStorageService {

    private static final Logger log = LoggerFactory.getLogger(FileStorageService.class);

    /** 只允许这三种格式 */
    private static final Set<String> ALLOWED_EXT = Set.of("jpg", "jpeg", "png", "webp");
    private static final long MAX_SIZE = 2L * 1024 * 1024;

    private final Path root;
    private final ConfigService configService;

    public FileStorageService(@Value("${app.upload-dir:./uploads}") String uploadDir, ConfigService configService) {
        this.root = Paths.get(uploadDir).toAbsolutePath().normalize();
        this.configService = configService;
    }

    /**
     * 保存图片，返回可访问的相对路径（如 /uploads/repair/xxx.png）。
     */
    public SavedFile save(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_REQUIRED, "文件不能为空");
        }
        long maxSize = configService.getLong("upload.max-size-bytes", MAX_SIZE);
        if (file.getSize() > maxSize) {
            throw new BizException(ErrorCode.BUSINESS_RULE, "图片不能超过 " + (maxSize / (1024 * 1024)) + "MB");
        }
        String original = file.getOriginalFilename() == null ? "" : file.getOriginalFilename();
        String ext = extOf(original);
        if (!ALLOWED_EXT.contains(ext)) {
            throw new BizException(ErrorCode.BUSINESS_RULE, "只允许 jpg、png、webp 格式");
        }
        byte[] head = readHead(file);
        if (!magicMatches(ext, head)) {
            // 后缀与文件头不一致：拒绝，防止改扩展名绕过
            throw new BizException(ErrorCode.BUSINESS_RULE, "文件内容与扩展名不符");
        }

        String name = UUID.randomUUID().toString().replace("-", "") + "." + ext;
        // 存储路径不可预测：repair/<随机8位子目录>/<UUID>.<ext>
        String seg = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        Path dir = root.resolve("repair").resolve(seg);
        try {
            Files.createDirectories(dir);
            try (InputStream in = file.getInputStream()) {
                Files.copy(in, dir.resolve(name), StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException ex) {
            log.error("保存图片失败", ex);
            throw new BizException(ErrorCode.SERVICE_UNAVAILABLE, "图片保存失败");
        }
        String url = "/uploads/repair/" + seg + "/" + name;
        log.info("图片已保存: {} ({} bytes)", url, file.getSize());
        return new SavedFile(url, name, file.getSize(), file.getContentType());
    }

    /** 上传根目录（供孤儿文件清理使用）。 */
    public Path root() {
        return root;
    }

    private String extOf(String filename) {
        int dot = filename.lastIndexOf('.');
        if (dot < 0 || dot == filename.length() - 1) {
            return "";
        }
        return filename.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private byte[] readHead(MultipartFile file) {
        try (InputStream in = file.getInputStream()) {
            return in.readNBytes(12);
        } catch (IOException ex) {
            throw new BizException(ErrorCode.PARAM_INVALID, "文件读取失败");
        }
    }

    /** 文件头魔数校验：JPEG(FFD8FF) / PNG(89504E47) / WEBP(RIFF....WEBP)。 */
    private boolean magicMatches(String ext, byte[] head) {
        if (head.length < 4) {
            return false;
        }
        return switch (ext) {
            case "jpg", "jpeg" -> (head[0] & 0xFF) == 0xFF && (head[1] & 0xFF) == 0xD8 && (head[2] & 0xFF) == 0xFF;
            case "png" -> (head[0] & 0xFF) == 0x89 && head[1] == 'P' && head[2] == 'N' && head[3] == 'G';
            case "webp" -> head.length >= 12
                    && head[0] == 'R' && head[1] == 'I' && head[2] == 'F' && head[3] == 'F'
                    && head[8] == 'W' && head[9] == 'E' && head[10] == 'B' && head[11] == 'P';
            default -> false;
        };
    }

    /** 保存结果。 */
    public record SavedFile(String url, String fileName, long size, String contentType) {
    }
}
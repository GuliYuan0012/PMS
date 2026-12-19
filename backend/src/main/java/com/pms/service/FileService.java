package com.pms.service;

import com.pms.common.BizException;
import com.pms.common.ErrorCode;
import com.pms.security.OwnershipChecker;
import com.pms.security.UserPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/**
 * 统一文件服务（attachment 表为唯一入口）：
 * <ul>
 *   <li>上传：后缀白名单 + 魔数校验 + 2MB（sys_config）+ UUID 重命名 + 按 businessType 分目录（随机子目录，路径不可预测）</li>
 *   <li>按业务查询、软删除、孤儿清理（复用现有 @Scheduled 调度）</li>
 *   <li>兼容旧上传：{@link #uploadLegacy} 仅落盘不写附件行（旧 URL 字段业务继续使用）</li>
 * </ul>
 */
@Service
public class FileService {

    private static final Logger log = LoggerFactory.getLogger(FileService.class);
    private static final Set<String> BUSINESS_TYPES = Set.of(
            "REPAIR_ORDER", "NOTICE", "INSPECTION", "RENOVATION", "LEASE", "INCIDENT", "ACCEPTANCE", "KEY", "OTHER");
    private static final Set<String> ALLOWED_EXT = Set.of("jpg", "jpeg", "png", "webp");
    private static final long MAX_SIZE = 2L * 1024 * 1024;
    private static final String LEGACY_DEFAULT_TYPE = "REPAIR_ORDER";

    private final JdbcTemplate jdbc;
    private final ConfigService configService;
    private final OwnershipChecker ownershipChecker;
    private final AuditLogService auditLogService;
    private final Path root;

    public FileService(JdbcTemplate jdbc, ConfigService configService, OwnershipChecker ownershipChecker,
                       AuditLogService auditLogService, @Value("${app.upload-dir:./uploads}") String uploadDir) {
        this.jdbc = jdbc;
        this.configService = configService;
        this.ownershipChecker = ownershipChecker;
        this.auditLogService = auditLogService;
        this.root = Paths.get(uploadDir).toAbsolutePath().normalize();
    }

    /** 落盘结果（旧上传接口返回结构）。 */
    public record SavedFile(String url, String fileName, long size, String contentType) {
    }

    // ---------------- 统一上传入口 ----------------

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> upload(MultipartFile file, String businessType, Long businessId) {
        String type = normBusinessType(businessType);
        if (businessId == null) {
            throw new BizException(ErrorCode.PARAM_REQUIRED, "业务ID不能为空");
        }
        Long userId = ownershipChecker.currentUserId();
        if (!bizExists(type, businessId)) {
            throw new BizException(ErrorCode.NOT_FOUND, "关联业务不存在：" + type + ":" + businessId);
        }
        assertBizAccess(type, businessId, userId);

        SavedFile saved = store(file, type);
        String original = sanitizeFileName(file.getOriginalFilename());
        jdbc.update("insert into attachment (biz_type, biz_id, file_name, file_path, content_type, size_bytes, uploader_id) "
                        + "values (?, ?, ?, ?, ?, ?, ?)",
                type, businessId, original, saved.url(), saved.contentType(), saved.size(), userId);
        Long id = jdbc.queryForObject("select last_insert_id()", Long.class);
        auditLogService.record(userId, "ATTACHMENT_UPLOAD", "attachment:" + id,
                "biz=" + type + ":" + businessId + ",file=" + original);
        return detail(id);
    }

    /**
     * 兼容旧上传（/api/uploads/image 无业务ID 场景）：只做统一校验与落盘，不写附件行。
     * businessType 缺省按 REPAIR_ORDER（目录 repair），保持旧 URL 前缀。
     */
    public SavedFile uploadLegacy(MultipartFile file, String businessType) {
        String type = (businessType == null || businessType.isBlank())
                ? LEGACY_DEFAULT_TYPE : normBusinessType(businessType);
        return store(file, type);
    }

    /** 校验逻辑唯一实现：白名单 + 魔数 + 大小上限 + UUID 重命名 + 按业务类型分目录（随机子目录）。 */
    private SavedFile store(MultipartFile file, String businessType) {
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
            throw new BizException(ErrorCode.BUSINESS_RULE, "文件内容与扩展名不符");
        }

        String name = UUID.randomUUID().toString().replace("-", "") + "." + ext;
        // 按 businessType 分目录；再加随机子目录，路径不可预测
        String seg = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        String folder = dirOf(businessType);
        Path dir = root.resolve(folder).resolve(seg);
        try {
            Files.createDirectories(dir);
            try (InputStream in = file.getInputStream()) {
                Files.copy(in, dir.resolve(name), StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException ex) {
            log.error("保存文件失败", ex);
            throw new BizException(ErrorCode.SERVICE_UNAVAILABLE, "图片保存失败");
        }
        String url = "/uploads/" + folder + "/" + seg + "/" + name;
        log.info("文件已保存: {} ({} bytes, bizType={})", url, file.getSize(), businessType);
        return new SavedFile(url, name, file.getSize(), file.getContentType());
    }

    // ---------------- 查询 / 软删 / 明细 ----------------

    @Transactional(readOnly = true)
    public Map<String, Object> detail(Long id) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select a.id, a.biz_type, a.biz_id, a.file_name, a.file_path, a.content_type, a.size_bytes, "
                        + "a.uploader_id, u.real_name as uploader_name, a.created_at from attachment a "
                        + "left join sys_user u on u.id = a.uploader_id where a.id = ? and a.is_deleted = 0", id);
        if (rows.isEmpty()) {
            throw new BizException(ErrorCode.NOT_FOUND, "附件不存在或已删除");
        }
        return rows.get(0);
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> list(String businessType, Long businessId) {
        String type = normBusinessType(businessType);
        if (businessId == null) {
            throw new BizException(ErrorCode.PARAM_REQUIRED, "业务ID不能为空");
        }
        if (!bizExists(type, businessId)) {
            throw new BizException(ErrorCode.NOT_FOUND, "关联业务不存在：" + type + ":" + businessId);
        }
        assertBizAccess(type, businessId, ownershipChecker.currentUserId());
        return jdbc.queryForList(
                "select a.id, a.biz_type, a.biz_id, a.file_name, a.file_path, a.content_type, a.size_bytes, "
                        + "a.uploader_id, u.real_name as uploader_name, a.created_at from attachment a "
                        + "left join sys_user u on u.id = a.uploader_id "
                        + "where a.biz_type = ? and a.biz_id = ? and a.is_deleted = 0 order by a.id", type, businessId);
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select id, biz_type, biz_id, uploader_id from attachment where id = ? and is_deleted = 0", id);
        if (rows.isEmpty()) {
            throw new BizException(ErrorCode.NOT_FOUND, "附件不存在或已删除");
        }
        Map<String, Object> row = rows.get(0);
        String bizType = String.valueOf(row.get("biz_type"));
        Long bizId = ((Number) row.get("biz_id")).longValue();
        Long userId = ownershipChecker.currentUserId();

        // 删除校验业务引用：关联业务已不存在时拒绝手工删除（留给清理任务处理）
        if (!bizExists(bizType, bizId)) {
            throw new BizException(ErrorCode.BUSINESS_RULE, "关联业务已不存在，禁止删除（将由清理任务处理）");
        }
        boolean uploader = ((Number) row.get("uploader_id")).longValue() == userId;
        if (!uploader && !hasAuthority("attachment:manage")) {
            throw new BizException(ErrorCode.FORBIDDEN, "只能删除自己上传的附件");
        }
        if (isResident()) {
            assertBizAccess(bizType, bizId, userId);
        }
        jdbc.update("update attachment set is_deleted = 1, deleted_at = now(), deleted_by = ? where id = ?", userId, id);
        auditLogService.record(userId, "ATTACHMENT_DELETE", "attachment:" + id,
                "biz=" + bizType + ":" + bizId + ",soft=true");
    }

    /**
     * 业务表（租赁/巡检等 URL 字段）里的历史/存量 URL 登记到 attachment 表（幂等，不改业务表结构）。
     * 各模块创建/更新业务后调用，统一在附件表中可查。
     */
    @Transactional(rollbackFor = Exception.class)
    public int registerUrls(String businessType, Long businessId, String urls, Long uploaderId) {
        String type = normBusinessType(businessType);
        if (businessId == null || urls == null || urls.isBlank()) {
            return 0;
        }
        int added = 0;
        for (String u : urls.split(",")) {
            String url = u.trim();
            if (!url.startsWith("/uploads/")) {
                continue;
            }
            Integer exists = jdbc.queryForObject(
                    "select count(*) from attachment where biz_type = ? and biz_id = ? and file_path = ? and is_deleted = 0",
                    Integer.class, type, businessId, url);
            if (exists != null && exists > 0) {
                continue;
            }
            String name = url.substring(url.lastIndexOf('/') + 1);
            jdbc.update("insert into attachment (biz_type, biz_id, file_name, file_path, content_type, size_bytes, uploader_id) "
                            + "values (?, ?, ?, ?, null, null, ?)",
                    type, businessId, name, url, uploaderId == null ? 0L : uploaderId);
            added++;
        }
        return added;
    }

    // ---------------- 孤儿文件清理（复用现有 @Scheduled） ----------------

    @Scheduled(cron = "${app.attachment.cleanup.cron:0 30 3 * * *}")
    public void cleanupScheduled() {
        try {
            cleanup();
        } catch (Exception ex) {
            log.warn("附件清理任务异常（已忽略）: {}", ex.getMessage());
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> cleanup() {
        int orphanHours = Math.max(1, configService.getInt("attachment.orphan-hours", 24));
        int purgeDays = Math.max(1, configService.getInt("attachment.purge-days", 7));

        // 1) 仍被引用的 URL：未删除附件 + 业务表里的 URL 字段（存量上传）
        Set<String> referenced = new LinkedHashSet<>();
        for (Map<String, Object> r : jdbc.queryForList("select file_path from attachment where is_deleted = 0")) {
            addUrl(referenced, String.valueOf(r.get("file_path")));
        }
        for (Map<String, Object> r : jdbc.queryForList(
                "select attachment_urls as urls from lease_contract where attachment_urls is not null")) {
            addUrlList(referenced, String.valueOf(r.get("urls")));
        }
        for (Map<String, Object> r : jdbc.queryForList(
                "select image_urls as urls from inspection_record where image_urls is not null")) {
            addUrlList(referenced, String.valueOf(r.get("urls")));
        }

        // 2) 彻底清理超过保留期的软删记录（含物理文件）
        int rowsPurged = 0;
        int filesPurged = 0;
        List<Map<String, Object>> deleted = jdbc.queryForList(
                "select id, file_path from attachment where is_deleted = 1 and deleted_at is not null "
                        + "and deleted_at < date_sub(now(), interval ? day)", purgeDays);
        for (Map<String, Object> row : deleted) {
            String url = row.get("file_path") == null ? null : String.valueOf(row.get("file_path"));
            boolean stillReferenced = url != null && referenced.contains(relOf(url));
            if (!stillReferenced && deletePhysical(url)) {
                filesPurged++;
            }
            jdbc.update("delete from attachment where id = ?", ((Number) row.get("id")).longValue());
            rowsPurged++;
        }

        // 3) 清理磁盘上无引用的孤儿文件（超过保留小时数）
        Instant cutoff = Instant.now().minus(orphanHours, ChronoUnit.HOURS);
        int scanned = 0;
        int filesDeleted = 0;
        if (Files.isDirectory(root)) {
            try (Stream<Path> stream = Files.walk(root)) {
                List<Path> paths = stream.filter(Files::isRegularFile).toList();
                for (Path p : paths) {
                    scanned++;
                    String rel = root.relativize(p).toString().replace("\\", "/");
                    if (referenced.contains(rel)) {
                        continue;
                    }
                    FileTime mtime = Files.getLastModifiedTime(p);
                    if (mtime.toInstant().isAfter(cutoff)) {
                        continue;
                    }
                    try {
                        Files.deleteIfExists(p);
                        filesDeleted++;
                    } catch (IOException ex) {
                        log.warn("删除孤儿文件失败: {}, err={}", rel, ex.getMessage());
                    }
                }
            } catch (IOException ex) {
                log.warn("扫描上传目录失败: {}", ex.getMessage());
            }
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("filesDeleted", filesDeleted);
        out.put("filesPurged", filesPurged);
        out.put("rowsPurged", rowsPurged);
        out.put("scannedFiles", scanned);
        if (filesDeleted + filesPurged + rowsPurged > 0) {
            auditLogService.record(1L, "ATTACHMENT_CLEANUP", "attachment",
                    "filesDeleted=" + filesDeleted + ",filesPurged=" + filesPurged + ",rowsPurged=" + rowsPurged);
        }
        return out;
    }

    /** 上传根目录（清理任务与测试使用）。 */
    public Path root() {
        return root;
    }

    // ---------------- 工具 ----------------

    private String dirOf(String businessType) {
        return switch (businessType) {
            case "REPAIR_ORDER" -> "repair";
            case "NOTICE" -> "notice";
            case "INSPECTION" -> "inspection";
            case "RENOVATION" -> "renovation";
            case "LEASE" -> "lease";
            case "INCIDENT" -> "incident";
            case "ACCEPTANCE" -> "acceptance";
            case "KEY" -> "key";
            default -> "files";
        };
    }

    private void addUrlList(Set<String> referenced, String urls) {
        if (urls == null || urls.isBlank()) {
            return;
        }
        for (String u : urls.split(",")) {
            addUrl(referenced, u);
        }
    }

    private void addUrl(Set<String> referenced, String url) {
        if (url == null || url.isBlank()) {
            return;
        }
        referenced.add(relOf(url.trim()));
    }

    /** /uploads/xxx -> xxx（对应上传根目录相对路径）。 */
    private String relOf(String url) {
        String u = url;
        if (u.startsWith("/uploads/")) {
            u = u.substring("/uploads/".length());
        }
        return u;
    }

    private boolean deletePhysical(String url) {
        if (url == null || url.isBlank()) {
            return false;
        }
        Path target = root.resolve(relOf(url)).normalize();
        if (!target.startsWith(root)) {
            return false;
        }
        try {
            return Files.deleteIfExists(target);
        } catch (IOException ex) {
            log.warn("删除附件物理文件失败: {}, err={}", url, ex.getMessage());
            return false;
        }
    }

    private String normBusinessType(String businessType) {
        String t = businessType == null ? "" : businessType.trim().toUpperCase(Locale.ROOT);
        if (!BUSINESS_TYPES.contains(t)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "业务类型不合法：" + businessType);
        }
        return t;
    }

    private boolean bizExists(String type, Long bizId) {
        String table = switch (type) {
            case "REPAIR_ORDER", "ACCEPTANCE" -> "repair_order";
            case "NOTICE" -> "notice";
            case "INSPECTION" -> "inspection_record";
            case "RENOVATION" -> "renovation_record";
            case "LEASE" -> "lease_contract";
            case "INCIDENT" -> "incident";
            case "KEY" -> "key_record";
            default -> null;
        };
        if (table == null) {
            return bizId != null && bizId > 0;
        }
        Integer n = jdbc.queryForObject("select count(*) from " + table + " where id = ?", Integer.class, bizId);
        return n != null && n > 0;
    }

    /** 住户只能为本人业务上传/查看附件；员工/超管放行。 */
    private void assertBizAccess(String type, Long bizId, Long userId) {
        if (!isResident()) {
            return;
        }
        boolean allowed = switch (type) {
            case "REPAIR_ORDER", "ACCEPTANCE" -> {
                List<Long> rows = jdbc.query("select creator_id from repair_order where id = ?",
                        (rs, i) -> rs.getLong(1), bizId);
                yield !rows.isEmpty() && rows.get(0).equals(userId);
            }
            case "LEASE" -> {
                List<Long> rows = jdbc.query(
                        "select u.id from lease_contract c join resident r on r.id = c.lessee_resident_id "
                                + "join sys_user u on u.id = r.user_id where c.id = ?",
                        (rs, i) -> rs.getLong(1), bizId);
                yield !rows.isEmpty() && rows.get(0).equals(userId);
            }
            default -> false;
        };
        if (!allowed) {
            throw new BizException(ErrorCode.FORBIDDEN, "无权访问该业务的附件");
        }
    }

    private boolean isResident() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.getPrincipal() instanceof UserPrincipal p && "RESIDENT".equals(p.role());
    }

    private boolean hasAuthority(String authority) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null) {
            return false;
        }
        for (GrantedAuthority a : auth.getAuthorities()) {
            if (authority.equals(a.getAuthority())) {
                return true;
            }
        }
        return false;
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

    private String sanitizeFileName(String name) {
        if (name == null || name.isBlank()) {
            return "file";
        }
        String n = name.replace('\\', '/');
        int idx = n.lastIndexOf('/');
        if (idx >= 0) {
            n = n.substring(idx + 1);
        }
        n = n.replaceAll("[\\r\\n\\t]", "").trim();
        return n.length() > 200 ? n.substring(0, 200) : n;
    }
}

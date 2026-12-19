package com.pms.service;

import com.pms.common.BizException;
import com.pms.common.ErrorCode;
import com.pms.security.OwnershipChecker;
import com.pms.security.UserPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/** 统一附件：上传（复用魔数校验/大小限制/随机路径）、按业务查询、软删除、孤儿文件清理。 */
@Service
public class AttachmentService {

    private static final Logger log = LoggerFactory.getLogger(AttachmentService.class);
    private static final Set<String> BIZ_TYPES = Set.of(
            "REPAIR_ORDER", "NOTICE", "INSPECTION", "RENOVATION", "LEASE", "INCIDENT", "ACCEPTANCE", "OTHER");

    private final JdbcTemplate jdbc;
    private final FileStorageService storageService;
    private final OwnershipChecker ownershipChecker;
    private final AuditLogService auditLogService;
    private final ConfigService configService;

    public AttachmentService(JdbcTemplate jdbc, FileStorageService storageService, OwnershipChecker ownershipChecker,
                             AuditLogService auditLogService, ConfigService configService) {
        this.jdbc = jdbc;
        this.storageService = storageService;
        this.ownershipChecker = ownershipChecker;
        this.auditLogService = auditLogService;
        this.configService = configService;
    }

    // ---------------- 上传 ----------------

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> upload(MultipartFile file, String bizType, Long bizId) {
        String type = normBizType(bizType);
        if (bizId == null) {
            throw new BizException(ErrorCode.PARAM_REQUIRED, "业务ID不能为空");
        }
        Long userId = ownershipChecker.currentUserId();
        if (!bizExists(type, bizId)) {
            throw new BizException(ErrorCode.NOT_FOUND, "关联业务不存在：" + type + ":" + bizId);
        }
        assertBizAccess(type, bizId, userId);

        // 复用现有上传校验：扩展名白名单 + 文件头魔数 + sys_config 大小上限 + 随机路径
        FileStorageService.SavedFile saved = storageService.save(file);
        String original = sanitizeFileName(file.getOriginalFilename());
        jdbc.update("insert into attachment (biz_type, biz_id, file_name, file_path, content_type, size_bytes, uploader_id) "
                        + "values (?, ?, ?, ?, ?, ?, ?)",
                type, bizId, original, saved.url(), saved.contentType(), saved.size(), userId);
        Long id = jdbc.queryForObject("select last_insert_id()", Long.class);
        auditLogService.record(userId, "ATTACHMENT_UPLOAD", "attachment:" + id,
                "biz=" + type + ":" + bizId + ",file=" + original);
        return detail(id);
    }

    // ---------------- 查询 ----------------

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
    public List<Map<String, Object>> list(String bizType, Long bizId) {
        String type = normBizType(bizType);
        if (bizId == null) {
            throw new BizException(ErrorCode.PARAM_REQUIRED, "业务ID不能为空");
        }
        if (!bizExists(type, bizId)) {
            throw new BizException(ErrorCode.NOT_FOUND, "关联业务不存在：" + type + ":" + bizId);
        }
        assertBizAccess(type, bizId, ownershipChecker.currentUserId());
        return jdbc.queryForList(
                "select a.id, a.biz_type, a.biz_id, a.file_name, a.file_path, a.content_type, a.size_bytes, "
                        + "a.uploader_id, u.real_name as uploader_name, a.created_at from attachment a "
                        + "left join sys_user u on u.id = a.uploader_id "
                        + "where a.biz_type = ? and a.biz_id = ? and a.is_deleted = 0 order by a.id", type, bizId);
    }

    // ---------------- 软删除 ----------------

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

    // ---------------- 孤儿文件清理 ----------------

    /** 每天 03:30 清理无引用物理文件与超过保留期的软删记录。 */
    @Scheduled(cron = "${app.attachment.cleanup.cron:0 30 3 * * *}")
    public void cleanupScheduled() {
        try {
            cleanup();
        } catch (Exception ex) {
            log.warn("附件清理任务异常（已忽略）: {}", ex.getMessage());
        }
    }

    /** 清理：返回 {filesDeleted, filesPurged, rowsPurged, scannedFiles}。 */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> cleanup() {
        int orphanHours = Math.max(1, configService.getInt("attachment.orphan-hours", 24));
        int purgeDays = Math.max(1, configService.getInt("attachment.purge-days", 7));
        Path root = storageService.root();

        // 1) 收集仍被引用的 URL：未删除附件 + 业务表里的 URL 字段（存量上传）
        Set<String> referenced = new LinkedHashSet<>();
        for (Map<String, Object> r : jdbc.queryForList(
                "select file_path from attachment where is_deleted = 0")) {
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
            if (!stillReferenced) {
                if (deletePhysical(root, url)) {
                    filesPurged++;
                }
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

    // ---------------- 工具 ----------------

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

    private boolean deletePhysical(Path root, String url) {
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

    private String normBizType(String bizType) {
        String t = bizType == null ? "" : bizType.trim().toUpperCase();
        if (!BIZ_TYPES.contains(t)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "业务类型不合法：" + bizType);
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
            default -> null;
        };
        if (table == null) {
            // OTHER：无具体业务表，仅要求正整数业务ID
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

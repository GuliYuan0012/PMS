package com.pms.service;

import com.pms.audit.Audit;
import com.pms.common.BizException;
import com.pms.common.ErrorCode;
import com.pms.config.ConfigCrypto;
import jakarta.annotation.PostConstruct;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 系统配置读取工具：启动加载 + 内存缓存 + 修改即时生效 + 加密存储 + 默认值兜底。
 *
 * <p>加密项（encrypted=1）在库中存 AES-GCM 密文，缓存中保存明文；管理端列表对加密项返回掩码。
 */
@Service
public class ConfigService {

    private static final Logger log = LoggerFactory.getLogger(ConfigService.class);
    public static final String MASK = "******";

    private final JdbcTemplate jdbc;
    private final ConfigCrypto crypto;
    /** key -> 明文值 */
    private final Map<String, String> cache = new ConcurrentHashMap<>();

    public ConfigService(JdbcTemplate jdbc, ConfigCrypto crypto) {
        this.jdbc = jdbc;
        this.crypto = crypto;
    }

    /** 启动加载全部配置到缓存。 */
    @PostConstruct
    public void load() {
        reloadAll();
    }

    @Transactional(readOnly = true)
    public void reloadAll() {
        try {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "select config_key, config_value, encrypted from sys_config");
            for (Map<String, Object> row : rows) {
                String key = String.valueOf(row.get("config_key"));
                boolean enc = isEncrypted(row.get("encrypted"));
                String stored = row.get("config_value") == null ? "" : String.valueOf(row.get("config_value"));
                try {
                    cache.put(key, enc ? crypto.decrypt(stored) : stored);
                } catch (Exception e) {
                    log.warn("配置项解密失败（使用默认值兜底）: key={}, err={}", key, e.getMessage());
                }
            }
        } catch (Exception e) {
            // 表不存在/数据库未就绪时不影响启动，读取时走默认值兜底
            log.warn("加载系统配置失败（将使用默认值兜底）: {}", e.getMessage());
        }
    }

    // ---------------- 读取（带默认值兜底） ----------------

    public String get(String key, String defaultValue) {
        if (key == null) {
            return defaultValue;
        }
        String v = cache.get(key);
        if (v != null) {
            return v;
        }
        // 缓存未命中：从库补一次（例如其他实例刚修改）
        try {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "select config_value, encrypted from sys_config where config_key = ?", key);
            if (!rows.isEmpty()) {
                boolean enc = isEncrypted(rows.get(0).get("encrypted"));
                String stored = String.valueOf(rows.get(0).get("config_value"));
                String plain = enc ? crypto.decrypt(stored) : stored;
                cache.put(key, plain);
                return plain;
            }
        } catch (Exception e) {
            log.warn("读取配置失败（使用默认值）: key={}, err={}", key, e.getMessage());
        }
        return defaultValue;
    }

    public int getInt(String key, int defaultValue) {
        String v = get(key, null);
        if (v == null || v.isBlank()) {
            return defaultValue;
        }
        try {
            return Integer.parseInt(v.trim());
        } catch (NumberFormatException e) {
            log.warn("配置值不是整数（使用默认值）: key={}, value={}", key, v);
            return defaultValue;
        }
    }

    public long getLong(String key, long defaultValue) {
        String v = get(key, null);
        if (v == null || v.isBlank()) {
            return defaultValue;
        }
        try {
            return Long.parseLong(v.trim());
        } catch (NumberFormatException e) {
            log.warn("配置值不是长整数（使用默认值）: key={}, value={}", key, v);
            return defaultValue;
        }
    }

    public boolean getBoolean(String key, boolean defaultValue) {
        String v = get(key, null);
        if (v == null) {
            return defaultValue;
        }
        return "true".equalsIgnoreCase(v.trim()) || "1".equals(v.trim());
    }

    // ---------------- 管理端：查询 / 修改 ----------------

    @Transactional(readOnly = true)
    public List<Map<String, Object>> listForAdmin() {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select id, config_key, config_value, encrypted, description, updated_by, updated_at, config_group "
                        + "from sys_config order by config_group, id");
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            out.add(toAdminItem(row));
        }
        return out;
    }

    @Audit(module = "config", action = "CONFIG_CREATE", target = "sys_config", idParam = 0)
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> create(String key, String configValue, String description, Boolean encrypted,
                                      String configGroup, Long actorId) {
        String group = normalizeGroup(configGroup, "通用");
        String k = (key == null) ? "" : key.trim();
        if (!k.matches("[a-zA-Z][a-zA-Z0-9._-]{1,99}")) {
            throw new BizException(ErrorCode.PARAM_INVALID, "配置键只能由字母/数字/._- 组成，且以字母开头（2~100 位）");
        }
        if (configValue == null || configValue.isBlank()) {
            throw new BizException(ErrorCode.PARAM_REQUIRED, "配置值不能为空");
        }
        Integer exists = jdbc.queryForObject(
                "select count(*) from sys_config where config_key = ?", Integer.class, k);
        if (exists != null && exists > 0) {
            throw new BizException(ErrorCode.DUPLICATE_SUBMIT, "配置键已存在：" + k);
        }
        boolean enc = Boolean.TRUE.equals(encrypted);
        String stored = enc ? crypto.encrypt(configValue) : configValue;
        jdbc.update("insert into sys_config (config_key, config_value, description, encrypted, updated_by, config_group) "
                + "values (?, ?, ?, ?, ?, ?)", k, stored, blankToNull(description), enc ? 1 : 0, actorId, group);
        cache.put(k, configValue);
        return adminItem(k);
    }

    @Audit(module = "config", action = "CONFIG_UPDATE", target = "sys_config", idParam = 0)
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> update(String key, String configValue, String description, Boolean encrypted,
                                      String configGroup, Long actorId) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select config_key, config_value, encrypted, description, config_group from sys_config where config_key = ?", key);
        if (rows.isEmpty()) {
            throw new BizException(ErrorCode.NOT_FOUND, "配置项不存在：" + key);
        }
        Map<String, Object> old = rows.get(0);
        boolean oldEnc = isEncrypted(old.get("encrypted"));
        String oldStored = String.valueOf(old.get("config_value"));
        String oldPlain = oldEnc ? crypto.decrypt(oldStored) : oldStored;
        boolean newEnc = encrypted == null ? oldEnc : encrypted;
        // 配置值为空或等于掩码表示“不修改值”（加密项在页面上回显掩码）
        boolean keepValue = configValue == null || configValue.isBlank() || MASK.equals(configValue);
        String newPlain = keepValue ? oldPlain : configValue;
        String newStored = newEnc ? crypto.encrypt(newPlain) : newPlain;
        String newDesc = description != null && !description.isBlank() ? description.trim()
                : (old.get("description") == null ? null : String.valueOf(old.get("description")));
        String oldGroup = old.get("config_group") == null ? "通用" : String.valueOf(old.get("config_group"));
        String newGroup = normalizeGroup(configGroup, oldGroup);
        jdbc.update("update sys_config set config_value = ?, description = ?, encrypted = ?, updated_by = ?, "
                + "config_group = ?, updated_at = now() where config_key = ?",
                newStored, newDesc, newEnc ? 1 : 0, actorId, newGroup, key);
        // 修改即时生效：直接刷新缓存
        cache.put(key, newPlain);
        return adminItem(key);
    }


    private String normalizeGroup(String group, String fallback) {
        String g = group == null || group.isBlank() ? fallback : group.trim();
        if (g.length() > 50) {
            throw new BizException(ErrorCode.PARAM_INVALID, "配置分组不能超过 50 个字符");
        }
        return g;
    }

    /** 兼容旧签名：分组使用默认值（创建=通用 / 更新=保持原分组）。 */
    public Map<String, Object> create(String key, String configValue, String description, Boolean encrypted, Long actorId) {
        return create(key, configValue, description, encrypted, null, actorId);
    }

    /** 兼容旧签名：分组保持原值。 */
    public Map<String, Object> update(String key, String configValue, String description, Boolean encrypted, Long actorId) {
        return update(key, configValue, description, encrypted, null, actorId);
    }

    private Map<String, Object> adminItem(String key) {
        Map<String, Object> row = jdbc.queryForMap(
                "select id, config_key, config_value, encrypted, description, updated_by, updated_at, config_group "
                        + "from sys_config where config_key = ?", key);
        return toAdminItem(row);
    }

    private Map<String, Object> toAdminItem(Map<String, Object> row) {
        boolean enc = isEncrypted(row.get("encrypted"));
        String value;
        if (enc) {
            value = MASK;
        } else {
            value = row.get("config_value") == null ? "" : String.valueOf(row.get("config_value"));
        }
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("id", row.get("id"));
        item.put("configKey", row.get("config_key"));
        item.put("configValue", value);
        item.put("encrypted", enc);
        item.put("description", row.get("description"));
        item.put("updatedBy", row.get("updated_by"));
        item.put("updatedAt", row.get("updated_at"));
        item.put("configGroup", row.get("config_group") == null ? "通用" : row.get("config_group"));
        return item;
    }


    /** MySQL TINYINT(1) 在 JDBC 里可能返回 Boolean 或数字，统一处理。 */
    private boolean isEncrypted(Object v) {
        if (v == null) {
            return false;
        }
        if (v instanceof Boolean b) {
            return b;
        }
        if (v instanceof Number n) {
            return n.intValue() == 1;
        }
        String s = String.valueOf(v);
        return "1".equals(s) || "true".equalsIgnoreCase(s);
    }

    private String blankToNull(String v) {
        return v == null || v.isBlank() ? null : v.trim();
    }
}

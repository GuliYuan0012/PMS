package com.pms.service;

import com.pms.common.BizException;
import com.pms.common.ErrorCode;
import com.pms.security.OwnershipChecker;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 公告：管理端 CRUD/发布/撤回 + 住户端列表/详情/阅读记录。 */
@Service
public class NoticeService {

    private static final Set<String> SCOPE_TYPES = Set.of("ALL", "BUILDING");
    private static final Set<String> STATUSES = Set.of("DRAFT", "PUBLISHED", "REVOKED");

    private final JdbcTemplate jdbc;
    private final OwnershipChecker ownershipChecker;
    private final AuditLogService auditLogService;

    public NoticeService(JdbcTemplate jdbc, OwnershipChecker ownershipChecker, AuditLogService auditLogService) {
        this.jdbc = jdbc;
        this.ownershipChecker = ownershipChecker;
        this.auditLogService = auditLogService;
    }

    // ---------------- 管理端 ----------------

    @Transactional(readOnly = true)
    public Map<String, Object> adminList(String status, String keyword, int page, int pageSize) {
        int p = page < 1 ? 1 : page;
        int size = pageSize < 1 ? 20 : Math.min(pageSize, 50);
        StringBuilder sql = new StringBuilder(
                "select n.id, n.title, n.content, n.scope_type, n.scope_value, n.publisher_id, "
                        + "u.real_name as publisher_name, n.published_at, n.status, n.created_at, "
                        + "(select count(*) from notice_read nr where nr.notice_id = n.id) as read_count "
                        + "from notice n left join sys_user u on u.id = n.publisher_id where 1=1");
        List<Object> args = new ArrayList<>();
        if (status != null && !status.isBlank()) {
            sql.append(" and n.status = ?");
            args.add(status);
        }
        if (keyword != null && !keyword.isBlank()) {
            sql.append(" and (n.title like ? or n.content like ?)");
            args.add("%" + keyword.trim() + "%");
            args.add("%" + keyword.trim() + "%");
        }
        sql.append(" order by n.id desc");
        List<Map<String, Object>> all = jdbc.queryForList(sql.toString(), args.toArray());
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("list", slice(all, p, size));
        result.put("total", all.size());
        return result;
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> create(String title, String content, String scopeType, String scopeValue, String status) {
        String t = require(title, "公告标题不能为空");
        String c = require(content, "公告内容不能为空");
        if (t.length() > 100) {
            throw new BizException(ErrorCode.PARAM_INVALID, "标题不能超过 100 字");
        }
        String type = normScope(scopeType);
        String value = normScopeValue(type, scopeValue);
        String st = (status == null || status.isBlank()) ? "DRAFT" : status;
        if (!"DRAFT".equals(st) && !"PUBLISHED".equals(st)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "新建公告状态只能是 DRAFT 或 PUBLISHED");
        }
        jdbc.update("insert into notice (title, content, scope_type, scope_value, publisher_id, published_at, status) "
                        + "values (?, ?, ?, ?, ?, now(), ?)",
                t, c, type, value, ownershipChecker.currentUserId(), st);
        Long id = jdbc.queryForObject("select last_insert_id()", Long.class);
        auditLogService.record(ownershipChecker.currentUserId(), "NOTICE_CREATE", "notice:" + id, t);
        return adminDetail(id);
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> update(Long id, String title, String content, String scopeType, String scopeValue) {
        Map<String, Object> row = adminDetail(id);
        if ("PUBLISHED".equals(row.get("status"))) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION, "已发布的公告请先撤回再编辑");
        }
        String t = require(title, "公告标题不能为空");
        String c = require(content, "公告内容不能为空");
        String type = normScope(scopeType);
        String value = normScopeValue(type, scopeValue);
        jdbc.update("update notice set title = ?, content = ?, scope_type = ?, scope_value = ? where id = ?",
                t, c, type, value, id);
        auditLogService.record(ownershipChecker.currentUserId(), "NOTICE_UPDATE", "notice:" + id, t);
        return adminDetail(id);
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> publish(Long id) {
        Map<String, Object> row = adminDetail(id);
        String st = (String) row.get("status");
        if (!"DRAFT".equals(st) && !"REVOKED".equals(st)) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION, "当前状态不能发布：" + st);
        }
        jdbc.update("update notice set status = 'PUBLISHED', published_at = now(), publisher_id = ? where id = ?",
                ownershipChecker.currentUserId(), id);
        auditLogService.record(ownershipChecker.currentUserId(), "NOTICE_PUBLISH", "notice:" + id, (String) row.get("title"));
        return adminDetail(id);
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> revoke(Long id) {
        Map<String, Object> row = adminDetail(id);
        if (!"PUBLISHED".equals(row.get("status"))) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION, "只有已发布的公告才能撤回");
        }
        jdbc.update("update notice set status = 'REVOKED' where id = ?", id);
        auditLogService.record(ownershipChecker.currentUserId(), "NOTICE_REVOKE", "notice:" + id, (String) row.get("title"));
        return adminDetail(id);
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        Map<String, Object> row = adminDetail(id);
        if (!"DRAFT".equals(row.get("status"))) {
            throw new BizException(ErrorCode.ILLEGAL_TRANSITION, "只有草稿可以删除，已发布公告请使用撤回");
        }
        jdbc.update("delete from notice_read where notice_id = ?", id);
        jdbc.update("delete from notice where id = ?", id);
        auditLogService.record(ownershipChecker.currentUserId(), "NOTICE_DELETE", "notice:" + id, "");
    }

    @Transactional(readOnly = true)
    public Map<String, Object> adminDetail(Long id) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select n.id, n.title, n.content, n.scope_type, n.scope_value, n.publisher_id, "
                        + "u.real_name as publisher_name, n.published_at, n.status, n.created_at, "
                        + "(select count(*) from notice_read nr where nr.notice_id = n.id) as read_count "
                        + "from notice n left join sys_user u on u.id = n.publisher_id where n.id = ?", id);
        if (rows.isEmpty()) {
            throw new BizException(ErrorCode.NOT_FOUND, "公告不存在");
        }
        return rows.get(0);
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> readers(Long id) {
        return jdbc.queryForList(
                "select nr.user_id, u.real_name, u.phone, nr.read_at from notice_read nr "
                        + "left join sys_user u on u.id = nr.user_id where nr.notice_id = ? order by nr.read_at desc", id);
    }

    // ---------------- 住户端 ----------------

    /** 住户可见公告（仅 PUBLISHED；BUILDING 范围按住户所在楼栋过滤）。 */
    @Transactional(readOnly = true)
    public Map<String, Object> myList(Long userId, String keyword, int page, int pageSize) {
        int p = page < 1 ? 1 : page;
        int size = pageSize < 1 ? 20 : Math.min(pageSize, 50);
        StringBuilder sql = new StringBuilder(
                "select n.id, n.title, n.content, n.scope_type, n.scope_value, n.publisher_id, "
                        + "u.real_name as publisher_name, n.published_at, n.status, "
                        + "(select count(*) from notice_read nr where nr.notice_id = n.id) as read_count, "
                        + "exists(select 1 from notice_read nr2 where nr2.notice_id = n.id and nr2.user_id = ?) as is_read "
                        + "from notice n left join sys_user u on u.id = n.publisher_id "
                        + "where n.status = 'PUBLISHED' and (n.scope_type = 'ALL' or (n.scope_type = 'BUILDING' "
                        + "and n.scope_value in (select distinct h.building_no from resident r join house h on h.id = r.house_id "
                        + "where r.user_id = ? and r.status = 'ACTIVE')))");
        List<Object> args = new ArrayList<>();
        args.add(userId);
        args.add(userId);
        if (keyword != null && !keyword.isBlank()) {
            sql.append(" and (n.title like ? or n.content like ?)");
            args.add("%" + keyword.trim() + "%");
            args.add("%" + keyword.trim() + "%");
        }
        sql.append(" order by n.published_at desc");
        List<Map<String, Object>> all = jdbc.queryForList(sql.toString(), args.toArray());
        int from = Math.min((p - 1) * size, all.size());
        int to = Math.min(from + size, all.size());
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("list", all.subList(from, to));
        result.put("total", all.size());
        return result;
    }

    /** 住户查看详情，同时记录阅读。撤回/未发布的公告不可见。 */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> detailForUser(Long userId, Long id) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select n.id, n.title, n.content, n.scope_type, n.scope_value, n.publisher_id, "
                        + "u.real_name as publisher_name, n.published_at, n.status, "
                        + "(select count(*) from notice_read nr where nr.notice_id = n.id) as read_count "
                        + "from notice n left join sys_user u on u.id = n.publisher_id "
                        + "where n.id = ? and n.status = 'PUBLISHED' "
                        + "and (n.scope_type = 'ALL' or (n.scope_type = 'BUILDING' and n.scope_value in "
                        + "  (select distinct h.building_no from resident r join house h on h.id = r.house_id "
                        + "    where r.user_id = ? and r.status = 'ACTIVE')))", id, userId);
        if (rows.isEmpty()) {
            throw new BizException(ErrorCode.NOT_FOUND, "公告不存在或已撤回");
        }
        jdbc.update("insert ignore into notice_read (notice_id, user_id, read_at) values (?, ?, now())", id, userId);
        Map<String, Object> row = rows.get(0);
        row.put("read_count", ((Number) row.get("read_count")).intValue() + 1);
        row.put("is_read", true);
        return row;
    }

    /** 仅记录阅读（列表点击进入详情前可用）。 */
    @Transactional(rollbackFor = Exception.class)
    public void markRead(Long userId, Long id) {
        detailForUser(userId, id);
    }

    // ---------------- 工具 ----------------

    private List<Map<String, Object>> slice(List<Map<String, Object>> all, int p, int size) {
        int from = Math.min((p - 1) * size, all.size());
        int to = Math.min(from + size, all.size());
        return all.subList(from, to);
    }

    private String require(String v, String message) {
        if (v == null || v.isBlank()) {
            throw new BizException(ErrorCode.PARAM_REQUIRED, message);
        }
        return v.trim();
    }

    private String normScope(String scopeType) {
        String t = (scopeType == null || scopeType.isBlank()) ? "ALL" : scopeType.trim().toUpperCase();
        if (!SCOPE_TYPES.contains(t)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "发布范围只能是 ALL 或 BUILDING");
        }
        return t;
    }

    private String normScopeValue(String type, String scopeValue) {
        if (!"BUILDING".equals(type)) {
            return null;
        }
        String v = (scopeValue == null) ? "" : scopeValue.trim();
        if (v.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "按楼栋发布时必须填写楼栋");
        }
        Integer exists = jdbc.queryForObject(
                "select count(*) from building where name = ?", Integer.class, v);
        if (exists == null || exists == 0) {
            throw new BizException(ErrorCode.PARAM_INVALID, "楼栋不存在：" + v);
        }
        return v;
    }
}
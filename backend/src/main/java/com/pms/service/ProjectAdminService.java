package com.pms.service;

import com.pms.common.BizException;
import com.pms.common.ErrorCode;
import com.pms.dto.request.ProjectRequest;
import com.pms.dto.response.PageResult;
import com.pms.dto.response.ProjectResponse;
import com.pms.entity.Project;
import com.pms.repository.ProjectRepository;
import com.pms.security.OwnershipChecker;
import java.util.Set;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.transaction.annotation.Transactional;

/** 小区（项目）管理。 */
@Service
public class ProjectAdminService {

    private static final Set<String> ALLOWED_STATUS = Set.of("ENABLED", "DISABLED");

    private final ProjectRepository projectRepository;
    private final JdbcTemplate jdbc;
    private final AuditLogService auditLogService;
    private final OwnershipChecker ownershipChecker;

    @PersistenceContext
    private EntityManager entityManager;

    public ProjectAdminService(ProjectRepository projectRepository,
                               JdbcTemplate jdbc,
                               AuditLogService auditLogService,
                               OwnershipChecker ownershipChecker) {
        this.projectRepository = projectRepository;
        this.jdbc = jdbc;
        this.auditLogService = auditLogService;
        this.ownershipChecker = ownershipChecker;
    }

    @Transactional(readOnly = true)
    public PageResult<ProjectResponse> list(int page, int pageSize, String keyword, String status) {
        int p = page < 1 ? 1 : page;
        int size = pageSize < 1 ? 20 : Math.min(pageSize, 50);
        var result = projectRepository.search(blank(keyword), blank(status),
                PageRequest.of(p - 1, size, Sort.by(Sort.Direction.DESC, "id")));
        return PageResult.of(result, ProjectResponse::of);
    }

    @Transactional(rollbackFor = Exception.class)
    public ProjectResponse create(ProjectRequest request) {
        String name = request.name().trim();
        if (projectRepository.findByNameAndDeletedFalse(name).isPresent()) {
            throw new BizException(ErrorCode.DUPLICATE_SUBMIT, "小区名称已存在：" + name);
        }
        Project p = new Project();
        p.setName(name);
        p.setAddress(request.address().trim());
        p.setArea(request.area());
        p.setBuildingCount(request.buildingCount() == null ? 0 : request.buildingCount());
        p.setPropertyCompany(blank(request.propertyCompany()));
        p.setContactName(blank(request.contactName()));
        p.setContactPhone(blank(request.contactPhone()));
        p.setStatus(validStatus(request.status()));
        p.setDeleted(false);
        Project saved = projectRepository.saveAndFlush(p);
        entityManager.refresh(saved);
        auditLogService.record(ownershipChecker.currentUserId(), "PROJECT_CREATE", "project:" + saved.getId(), saved.getName());
        return ProjectResponse.of(saved);
    }

    @Transactional(rollbackFor = Exception.class)
    public ProjectResponse update(Long id, ProjectRequest request) {
        Project p = projectRepository.findByIdAndDeletedFalse(id)
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, "小区不存在"));
        String name = request.name().trim();
        projectRepository.findByNameAndDeletedFalse(name)
                .filter(other -> !other.getId().equals(id))
                .ifPresent(other -> {
                    throw new BizException(ErrorCode.DUPLICATE_SUBMIT, "小区名称已存在：" + name);
                });
        p.setName(name);
        p.setAddress(request.address().trim());
        p.setArea(request.area());
        p.setBuildingCount(request.buildingCount() == null ? p.getBuildingCount() : request.buildingCount());
        p.setPropertyCompany(blank(request.propertyCompany()));
        p.setContactName(blank(request.contactName()));
        p.setContactPhone(blank(request.contactPhone()));
        p.setStatus(validStatus(request.status()));
        Project saved = projectRepository.saveAndFlush(p);
        entityManager.refresh(saved);
        auditLogService.record(ownershipChecker.currentUserId(), "PROJECT_UPDATE", "project:" + id, saved.getName());
        return ProjectResponse.of(saved);
    }

    /** 软删除：先校验是否有关联楼栋。 */
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        Project p = projectRepository.findByIdAndDeletedFalse(id)
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, "小区不存在"));
        Integer buildingCount = jdbc.queryForObject(
                "select count(distinct building_no) from house where project_id = ?", Integer.class, id);
        if (buildingCount != null && buildingCount > 0) {
            throw new BizException(ErrorCode.BUSINESS_RULE,
                    "该小区下仍有 " + buildingCount + " 栋楼栋，禁止删除，请先解绑房屋");
        }
        Integer houseCount = jdbc.queryForObject(
                "select count(*) from house where project_id = ?", Integer.class, id);
        if (houseCount != null && houseCount > 0) {
            throw new BizException(ErrorCode.BUSINESS_RULE,
                    "该小区下仍有 " + houseCount + " 套房屋，禁止删除，请先解绑房屋");
        }
        p.setDeleted(true);
        // flush：同事务内后续 JdbcTemplate 查询（如存在性校验/测试断言）才能看到软删除
        projectRepository.saveAndFlush(p);
        auditLogService.record(ownershipChecker.currentUserId(), "PROJECT_DELETE", "project:" + id, p.getName());
    }

    private String validStatus(String status) {
        String s = (status == null || status.isBlank()) ? "ENABLED" : status;
        if (!ALLOWED_STATUS.contains(s)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "状态只能是 ENABLED 或 DISABLED");
        }
        return s;
    }

    private String blank(String v) {
        return (v == null || v.isBlank()) ? null : v.trim();
    }
}
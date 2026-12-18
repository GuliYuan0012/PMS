package com.pms.repository;

import com.pms.entity.Project;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProjectRepository extends JpaRepository<Project, Long> {

    /** 未删除的按名称精确查找（用于唯一性校验）。 */
    Optional<Project> findByNameAndDeletedFalse(String name);

    Optional<Project> findByIdAndDeletedFalse(Long id);

    /** 分页查询：名称模糊 + 状态筛选，仅未删除。 */
    @Query("select p from Project p "
            + "where p.deleted = false "
            + "  and (:keyword is null or p.name like concat('%', :keyword, '%')) "
            + "  and (:status is null or p.status = :status) "
            + "order by p.id desc")
    Page<Project> search(@Param("keyword") String keyword,
                         @Param("status") String status,
                         Pageable pageable);
}
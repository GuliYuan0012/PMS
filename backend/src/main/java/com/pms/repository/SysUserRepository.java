package com.pms.repository;

import com.pms.entity.SysUser;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SysUserRepository extends JpaRepository<SysUser, Long> {

    Optional<SysUser> findByPhone(String phone);

    boolean existsByPhone(String phone);

    /** 用户管理列表：手机号/姓名模糊搜索，可按类型与状态过滤。 */
    @Query("select u from SysUser u "
            + "where (:keyword is null or u.phone like concat('%', :keyword, '%') "
            + "       or u.realName like concat('%', :keyword, '%')) "
            + "  and (:userType is null or u.userType = :userType) "
            + "  and (:status is null or u.status = :status) "
            + "order by u.id desc")
    Page<SysUser> search(@Param("keyword") String keyword,
                         @Param("userType") String userType,
                         @Param("status") String status,
                         Pageable pageable);
}
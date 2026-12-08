package com.pms.repository;

import com.pms.entity.SysUser;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** 用户账号数据访问，仅做存取，不含业务判断。 */
public interface SysUserRepository extends JpaRepository<SysUser, Long> {

    Optional<SysUser> findByPhone(String phone);

    boolean existsByPhone(String phone);
}
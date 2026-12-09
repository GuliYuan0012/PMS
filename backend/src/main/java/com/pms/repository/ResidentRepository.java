package com.pms.repository;

import com.pms.entity.Resident;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ResidentRepository extends JpaRepository<Resident, Long> {

    /** 判断某用户是否为该房屋的有效住户（业主/租户/成员），用于报修归属校验。 */
    Optional<Resident> findByHouseIdAndUserIdAndStatus(Long houseId, Long userId, String status);

    /** 某人名下所有有效房屋关系。 */
    List<Resident> findByUserIdAndStatus(Long userId, String status);
}
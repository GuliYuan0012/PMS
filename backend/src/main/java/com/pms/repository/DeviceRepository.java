package com.pms.repository;

import com.pms.entity.Device;
import org.springframework.data.jpa.repository.JpaRepository;

/** 设备台账 Repository（Mapper 层）。 */
public interface DeviceRepository extends JpaRepository<Device, Long> {

    long countByProjectId(Long projectId);
}
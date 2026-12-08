package com.pms.repository;

import com.pms.entity.RepairOrderLog;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RepairOrderLogRepository extends JpaRepository<RepairOrderLog, Long> {

    List<RepairOrderLog> findByOrderIdOrderByCreatedAtAsc(Long orderId);
}
package com.pms.repository;

import com.pms.entity.RepairReview;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RepairReviewRepository extends JpaRepository<RepairReview, Long> {

    boolean existsByOrderId(Long orderId);

    Page<RepairReview> findByWorkerId(Long workerId, Pageable pageable);
}
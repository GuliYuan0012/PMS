package com.pms.repository;

import com.pms.entity.RepairOrder;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RepairOrderRepository extends JpaRepository<RepairOrder, Long> {

    @Query("""
            select o from RepairOrder o
            where o.status in :statuses
              and (:category is null or o.category = :category)
              and (:keyword is null or o.description like concat('%', :keyword, '%'))
            """)
    Page<RepairOrder> search(@Param("statuses") List<String> statuses,
                             @Param("category") String category,
                             @Param("keyword") String keyword,
                             Pageable pageable);

    Page<RepairOrder> findByStatusInAndCreatorId(List<String> statuses, Long creatorId, Pageable pageable);

    Page<RepairOrder> findByStatus(String status, Pageable pageable);
}
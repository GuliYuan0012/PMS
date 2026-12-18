package com.pms.repository;

import com.pms.entity.Payment;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PaymentRepository extends JpaRepository<Payment, Long> {

    List<Payment> findByBillIdAndStatus(Long billId, String status);

    boolean existsByBillIdAndPayerIdAndStatus(Long billId, Long payerId, String status);

    Page<Payment> findByPayerId(Long payerId, Pageable pageable);

    Page<Payment> findByStatus(String status, Pageable pageable);

    List<Payment> findByStatusAndCreatedAtBefore(String status, LocalDateTime before);

    /** 物业员工数据范围：只查本小区房屋对应的支付流水。 */
    @Query("""
            select p from Payment p
            where p.billId in (select b.id from Bill b
                               where b.houseId in (select h.id from House h where h.projectId = :projectId))
            """)
    Page<Payment> findByProjectId(@Param("projectId") Long projectId, Pageable pageable);
}
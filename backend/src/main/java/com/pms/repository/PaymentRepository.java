package com.pms.repository;

import com.pms.entity.Payment;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PaymentRepository extends JpaRepository<Payment, Long> {

    List<Payment> findByBillIdAndStatus(Long billId, String status);

    boolean existsByBillIdAndPayerIdAndStatus(Long billId, Long payerId, String status);

    Page<Payment> findByPayerId(Long payerId, Pageable pageable);

    Page<Payment> findByStatus(String status, Pageable pageable);

    List<Payment> findByStatusAndCreatedAtBefore(String status, LocalDateTime before);
}
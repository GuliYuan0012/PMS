package com.pms.repository;

import com.pms.entity.Bill;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BillRepository extends JpaRepository<Bill, Long> {

    /** 我的账单：按房屋集合查，账期倒序。 */
    List<Bill> findByHouseIdInOrderByPeriodDesc(Collection<Long> houseIds);

    /** 悲观写锁：卖家确认时锁住"商品"，防止并发确认。 */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from Bill b where b.id = :id")
    Optional<Bill> findWithLockById(@Param("id") Long id);
}
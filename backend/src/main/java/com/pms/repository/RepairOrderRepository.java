package com.pms.repository;

import com.pms.entity.RepairOrder;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RepairOrderRepository extends JpaRepository<RepairOrder, Long> {

    @Query("""
            select o from RepairOrder o
            where o.status in :statuses
              and (:category is null or o.category = :category)
              and (:keyword is null or o.description like concat('%', :keyword, '%'))
              and (:projectId is null
                   or exists (select 1 from House h where h.id = o.houseId and h.projectId = :projectId))
            """)
    Page<RepairOrder> search(@Param("statuses") List<String> statuses,
                             @Param("category") String category,
                             @Param("keyword") String keyword,
                             @Param("projectId") Long projectId,
                             Pageable pageable);

    /** 住户：只检索自己提交的工单（数据权限下沉到 SQL）。 */
    @Query("""
            select o from RepairOrder o
            where o.creatorId = :creatorId
              and o.status in :statuses
              and (:category is null or o.category = :category)
              and (:keyword is null or o.description like concat('%', :keyword, '%'))
            """)
    Page<RepairOrder> searchByCreator(@Param("creatorId") Long creatorId,
                                      @Param("statuses") List<String> statuses,
                                      @Param("category") String category,
                                      @Param("keyword") String keyword,
                                      Pageable pageable);

    /**
     * 条件状态流转：带 status 前置条件，防止并发下重复流转。
     *
     * @return 受影响行数，0 表示状态已变（并发冲突）
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update RepairOrder o
               set o.status = :toStatus, o.assigneeId = :assigneeId
             where o.id = :id and o.status = :fromStatus
            """)
    int transitStatus(@Param("id") Long id,
                      @Param("fromStatus") String fromStatus,
                      @Param("toStatus") String toStatus,
                      @Param("assigneeId") Long assigneeId);

    /** 综合/材料费排序需要取出集合后在内存计算排名。 */
    @Query("""
            select o from RepairOrder o
            where o.creatorId = :creatorId
              and o.status in :statuses
              and (:category is null or o.category = :category)
              and (:keyword is null or o.description like concat('%', :keyword, '%'))
            order by o.createdAt desc
            """)
    List<RepairOrder> searchAllByCreator(@Param("creatorId") Long creatorId,
                                         @Param("statuses") List<String> statuses,
                                         @Param("category") String category,
                                         @Param("keyword") String keyword);}
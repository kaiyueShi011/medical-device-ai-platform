package com.medops.persistence.repository;

import com.medops.persistence.entity.AlertEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import java.time.Instant;
import java.util.List;

/**
 * 设备告警 Repository，提供告警的状态过滤、时间线查询和分页浏览。
 */
@Repository
public interface AlertRepository extends JpaRepository<AlertEntity, String> {

    /** 查询设备的特定状态告警，常用于获取设备当前 OPEN 告警列表 */
    List<AlertEntity> findByDeviceIdAndStatus(String deviceId, String status);

    /**
     * 查询设备在指定时间段内的告警时间线，按发生时间降序排列。
     * 使用 JPQL（而非派生方法）是因为需要同时约束 deviceId、时间范围和排序，
     * 派生方法名会过长且可读性差
     */
    @Query("SELECT a FROM AlertEntity a WHERE a.deviceId = :deviceId " +
           "AND a.occurredAt BETWEEN :from AND :to ORDER BY a.occurredAt DESC")
    List<AlertEntity> findTimeline(@Param("deviceId") String deviceId,
                                   @Param("from") Instant from,
                                   @Param("to") Instant to);

    /**
     * 分页查询特定状态的告警，按发生时间降序，用于运维控制台的告警大盘。
     * 结合 Pageable 避免一次性加载大量告警数据
     */
    Page<AlertEntity> findByStatusOrderByOccurredAtDesc(String status, Pageable pageable);
}

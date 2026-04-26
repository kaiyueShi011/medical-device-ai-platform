package com.medops.persistence.repository;

import com.medops.persistence.entity.DeviceEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import java.util.List;

/**
 * 设备 Repository，提供按站点和状态过滤的设备查询。
 */
@Repository
public interface DeviceRepository extends JpaRepository<DeviceEntity, String> {

    /** 查询站点下的所有设备，支持多站点隔离场景 */
    List<DeviceEntity> findBySiteId(String siteId);

    /**
     * 按状态过滤设备，常用查询：
     * - status = "OFFLINE" 获取离线设备进行巡检
     * - status = "FAULT" 获取故障设备优先处理
     */
    List<DeviceEntity> findByStatus(String status);
}

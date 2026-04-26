package com.medops.persistence.repository;

import com.medops.persistence.entity.TicketEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import java.util.List;

/**
 * 维修工单 Repository，提供设备维修历史和告警关联的查询入口。
 */
@Repository
public interface TicketRepository extends JpaRepository<TicketEntity, String> {

    /** 查询设备的所有工单历史，按创建时间降序，用于设备维修记录展示 */
    List<TicketEntity> findByDeviceIdOrderByCreatedAtDesc(String deviceId);

    /**
     * 通过告警 ID 查找关联工单，用于告警 -> 工单的快速跳转。
     * 一个告警可能对应多个工单（重复告警多次处理的场景）
     */
    List<TicketEntity> findByAlertId(String alertId);

    /**
     * 按状态过滤工单，按创建时间降序，用于工单看板视图。
     * 常用：status = "OPEN" 获取待处理工单队列
     */
    List<TicketEntity> findByStatusOrderByCreatedAtDesc(String status);
}

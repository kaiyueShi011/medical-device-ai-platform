package com.medops.persistence.repository;

import com.medops.common.enums.AgentState;
import com.medops.persistence.entity.AgentSessionEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import java.util.List;
import java.util.Optional;

/**
 * Agent 会话 Repository，提供会话的查询入口。
 * 主键为 String 类型的业务 ID（如 UUID），而非自增数字 ID。
 */
@Repository
public interface AgentSessionRepository extends JpaRepository<AgentSessionEntity, String> {

    /** 通过分布式追踪 ID 反查会话，用于链路追踪和日志关联 */
    Optional<AgentSessionEntity> findByTraceId(String traceId);

    /**
     * 查询指定用户的特定状态会话列表，常用于查询用户的活跃会话（如 RUNNING、WAITING_APPROVAL）。
     * 使用 IN 查询避免多次单状态查询，减少数据库往返次数
     */
    List<AgentSessionEntity> findByUserIdAndStateIn(String userId, List<AgentState> states);

    /** 查询设备关联的所有会话，用于设备诊断历史追溯 */
    List<AgentSessionEntity> findByDeviceId(String deviceId);
}

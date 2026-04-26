package com.medops.persistence.repository;

import com.medops.persistence.entity.AuditLogEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import java.util.List;

/**
 * 审计日志 Repository，主键为自增 Long 类型，与实体保持一致。
 * 所有查询均按时间升序排列，保证审计轨迹的时序正确性。
 */
@Repository
public interface AuditLogRepository extends JpaRepository<AuditLogEntity, Long> {

    /**
     * 按追踪 ID 获取完整的请求链路日志，升序排列还原操作时序。
     * 用于分布式链路追踪，关联跨服务的所有操作记录
     */
    List<AuditLogEntity> findByTraceIdOrderByCreatedAtAsc(String traceId);

    /**
     * 按会话 ID 获取该 Agent 会话的完整操作日志，升序排列重现执行过程。
     * AgentSessionController.getTrace() 使用此方法提供会话全链路视图
     */
    List<AuditLogEntity> findBySessionIdOrderByCreatedAtAsc(String sessionId);

    /**
     * 分页查询指定操作者的历史操作记录，降序展示最新动态。
     * 用于用户行为审计和操作历史查询
     */
    Page<AuditLogEntity> findByActorOrderByCreatedAtDesc(String actor, Pageable pageable);
}

package com.medops.persistence.repository;

import com.medops.persistence.entity.AgentPlanStepEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import java.util.List;

/**
 * Agent 执行计划步骤 Repository，提供步骤的顺序查询和状态过滤。
 */
@Repository
public interface AgentPlanStepRepository extends JpaRepository<AgentPlanStepEntity, String> {

    /**
     * 按执行顺序返回会话的所有步骤，Agent 执行引擎和前端展示均依赖此顺序。
     * ORDER BY stepNo 确保返回结果的顺序与规划时一致
     */
    List<AgentPlanStepEntity> findBySessionIdOrderByStepNo(String sessionId);

    /**
     * 查询会话中特定状态的步骤，常用于：
     * - 查找待执行步骤（status = "PENDING"）恢复中断的会话
     * - 查找待审批步骤（status = "WAITING_APPROVAL"）推进审批流程
     */
    List<AgentPlanStepEntity> findBySessionIdAndStatus(String sessionId, String status);
}

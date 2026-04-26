package com.medops.persistence.repository;

import com.medops.common.enums.ApprovalStatus;
import com.medops.persistence.entity.ApprovalTaskEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import java.util.List;
import java.util.Optional;

/**
 * 人工审批任务 Repository，提供审批工作流所需的各类查询入口。
 */
@Repository
public interface ApprovalTaskRepository extends JpaRepository<ApprovalTaskEntity, String> {

    /** 查询会话中待处理的审批任务，Agent 执行引擎用此判断会话是否被阻塞 */
    List<ApprovalTaskEntity> findBySessionIdAndStatus(String sessionId, ApprovalStatus status);

    /**
     * 通过步骤 ID 查找该步骤的待审批任务（PENDING 状态下最多一个），
     * 审批回调时通过 stepId 定位对应任务
     */
    Optional<ApprovalTaskEntity> findByStepIdAndStatus(String stepId, ApprovalStatus status);

    /** 查询所有特定状态的审批任务，按创建时间降序，用于审批管理界面展示待办列表 */
    List<ApprovalTaskEntity> findByStatusOrderByCreatedAtDesc(ApprovalStatus status);

    /** 查询所有审批任务历史，按创建时间降序，用于审批审计视图 */
    List<ApprovalTaskEntity> findAllByOrderByCreatedAtDesc();
}

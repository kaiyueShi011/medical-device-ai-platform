package com.medops.persistence.entity;

import com.medops.common.enums.ApprovalStatus;
import com.medops.common.enums.RiskLevel;
import io.hypersistence.utils.hibernate.type.json.JsonBinaryType;
import jakarta.persistence.*;
import lombok.Data;
import org.hibernate.annotations.Type;

import java.time.Instant;
import java.util.Map;

/**
 * 人工审批任务实体，实现 Human-in-the-Loop 控制机制。
 * 当 Agent 规划的步骤风险等级达到阈值时，自动创建审批任务，
 * 等待人工确认后 Agent 才能继续执行该步骤。
 */
@Data
@Entity
@Table(name = "approval_task")
public class ApprovalTaskEntity {
    @Id
    private String id;

    /** 关联的 Agent 会话 ID */
    @Column(name = "session_id", nullable = false)
    private String sessionId;

    /** 关联的计划步骤 ID，审批通过后对应步骤才能继续执行 */
    @Column(name = "step_id")
    private String stepId;

    /** 待审批的工具名称，让审批人清楚知道将要执行什么操作 */
    @Column(name = "tool_name", nullable = false)
    private String toolName;

    /**
     * 工具调用参数快照，jsonb 存储，方便审批人查看具体操作内容。
     * 与 AgentPlanStepEntity.params 保持一致，确保审批时看到的参数即实际执行参数
     */
    @Type(JsonBinaryType.class)
    @Column(columnDefinition = "jsonb")
    private Map<String, Object> params;

    /** 风险等级，字符串枚举，说明为何需要审批 */
    @Enumerated(EnumType.STRING)
    @Column(name = "risk_level", nullable = false)
    private RiskLevel riskLevel;

    /** 审批状态：PENDING（待审批）/ APPROVED（已批准）/ REJECTED（已拒绝） */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ApprovalStatus status;

    /** 发起审批的操作者（通常为 Agent 自身标识） */
    private String requester;

    /** 实际审批人 ID，审批后填充 */
    private String approver;

    /** 拒绝原因，TEXT 支持详细说明，仅拒绝时填充 */
    @Column(name = "reject_reason", columnDefinition = "TEXT")
    private String rejectReason;

    /** 审批超时时间，超时后 Agent 可选择跳过或中止步骤 */
    @Column(name = "expires_at")
    private Instant expiresAt;

    @Column(name = "created_at", updatable = false)
    private Instant createdAt;

    /** 审批决定（批准或拒绝）的时间，用于统计审批响应速度 */
    @Column(name = "decided_at")
    private Instant decidedAt;

    /** 持久化前设置创建时间与默认状态为 PENDING */
    @PrePersist
    protected void onCreate() {
        if (createdAt == null) createdAt = Instant.now();
        if (status == null) status = ApprovalStatus.PENDING;
    }
}

package com.medops.persistence.entity;

import com.medops.common.enums.RiskLevel;
import io.hypersistence.utils.hibernate.type.json.JsonBinaryType;
import jakarta.persistence.*;
import lombok.Data;
import org.hibernate.annotations.Type;

import java.time.Instant;
import java.util.Map;

/**
 * Agent 执行计划步骤实体，记录 Agent 规划出的每一个工具调用步骤。
 * 每个会话包含一个有序的步骤列表，步骤按 stepNo 顺序执行，高风险步骤需人工审批后才能执行。
 */
@Data
@Entity
@Table(name = "agent_plan_step")
public class AgentPlanStepEntity {
    @Id
    private String id;

    /** 所属会话 ID，外键关联 agent_session */
    @Column(name = "session_id", nullable = false)
    private String sessionId;

    /** 步骤序号，从 1 开始，决定执行顺序 */
    @Column(name = "step_no", nullable = false)
    private int stepNo;

    /** 要调用的工具名称，对应 Agent 工具注册表中的工具标识 */
    @Column(name = "tool_name", nullable = false)
    private String toolName;

    /**
     * 工具调用参数，jsonb 存储支持不同工具的异构参数结构，
     * 避免为每种工具单独建表
     */
    @Type(JsonBinaryType.class)
    @Column(columnDefinition = "jsonb")
    private Map<String, Object> params;

    /** 风险等级，字符串存储枚举值，HIGH/CRITICAL 级别需人工审批 */
    @Enumerated(EnumType.STRING)
    @Column(name = "risk_level", nullable = false)
    private RiskLevel riskLevel;

    /** 是否需要人工审批才能执行，由 riskLevel 评估后设置 */
    @Column(name = "requires_approval")
    private boolean requiresApproval;

    /** 步骤执行状态：待执行、运行中、已完成、失败、已跳过 */
    @Column(nullable = false)
    private String status;

    /**
     * 工具执行结果，jsonb 存储支持不同工具返回不同结构的结果，
     * 执行完成后填充
     */
    @Type(JsonBinaryType.class)
    @Column(columnDefinition = "jsonb")
    private Map<String, Object> result;

    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "completed_at")
    private Instant completedAt;
}

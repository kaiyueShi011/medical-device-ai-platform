package com.medops.agent.planner;

import com.medops.common.enums.RiskLevel;
import lombok.Builder;
import lombok.Data;

import java.util.Map;

/**
 * 执行计划步骤 —— 代表 Agent 计划中的单个工具调用任务。
 *
 * <p>由 PlannerAgent 生成，SupervisorAgent 按序执行，
 * ExecutorAgent 将执行状态持久化到数据库。
 */
@Data
@Builder
public class PlanStep {
    private String stepId;    // 步骤唯一 ID（UUID，数据库主键）
    private int stepNo;       // 步骤序号（1-based，决定执行顺序）
    private String toolName;  // 工具名称（与 @AgentTool.name 对应）
    private Map<String, Object> params; // 工具调用参数（LLM 生成的具体值）
    private RiskLevel riskLevel;        // 风险等级（来自工具注册表，非 LLM 生成）
    private boolean requiresApproval;   // 是否需要人工审批（高风险工具为 true）
    private String description;         // 步骤描述（LLM 生成的自然语言解释）
    private String entityId;            // 关联的数据库实体 ID（审批恢复时定位步骤用）
}

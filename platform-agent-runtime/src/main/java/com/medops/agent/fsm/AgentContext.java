package com.medops.agent.fsm;

import com.medops.agent.planner.PlanStep;
import com.medops.common.dto.CitationDto;
import com.medops.common.enums.AgentState;
import com.medops.llm.model.ChatMessage;
import lombok.Builder;
import lombok.Data;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Agent 上下文 —— 贯穿整个诊断流程的核心状态对象（有限状态机的数据载体）。
 *
 * <p>生命周期：由 AgentOrchestrator 创建，在 Router→Planner→Supervisor→Synthesizer
 * 各阶段之间传递，携带所有运行时状态信息。
 *
 * <p>使用 Lombok @Builder 便于各阶段仅设置自己关心的字段，其余使用默认值。
 */
@Data
@Builder
public class AgentContext {
    private String sessionId;    // 会话唯一 ID（支持多轮对话续接）
    private String traceId;      // 全链路追踪 ID（关联所有日志和 OpenTelemetry span）
    private String userId;       // 当前操作用户 ID（权限校验用）
    private String deviceId;     // 目标设备 ID（工具调用参数的主要来源）
    private String alertId;      // 触发诊断的告警 ID（可选，用于关联告警上下文）
    private String userMessage;  // 用户输入的故障描述原文

    // 当前 Agent 状态（状态机枚举）：IDLE→ROUTING→PLANNING→EXECUTING→REFLECTING→DONE/FAILED
    @Builder.Default
    private AgentState state = AgentState.IDLE;

    // 会话对话历史（含 system/user/assistant/tool 消息），传递给 LLM 提供多轮上下文
    @Builder.Default
    private List<ChatMessage> messages = new ArrayList<>();

    // 当前执行计划（PlannerAgent 生成的工具调用序列）
    @Builder.Default
    private List<PlanStep> plan = new ArrayList<>();

    // 当前执行到的步骤索引（SupervisorAgent 推进此值驱动执行循环）
    private int currentStepIndex;

    // 知识库引用来源列表（KnowledgeAgent 检索后写入，最终随响应返回给前端展示）
    @Builder.Default
    private List<CitationDto> citations = new ArrayList<>();

    // 工具执行结果证据表（key=步骤标识, value=工具返回数据，供 ReflectionEngine 评估）
    @Builder.Default
    private Map<String, Object> evidence = new HashMap<>();

    private String conclusion;            // 最终诊断结论（由结论合成步骤写入）
    private String errorMessage;          // 错误信息（FAILED 状态时写入）
    private String pendingApprovalTaskId; // 等待审批的任务 ID（APPROVAL_WAIT 状态时写入）

    private Instant startedAt;    // 诊断开始时间（用于耗时统计）
    private Instant completedAt;  // 诊断完成时间

    // 工具执行结果摘要列表（每步执行后追加，供结论合成 LLM 汇总证据）
    @Builder.Default
    private List<String> toolResultSummaries = new ArrayList<>();

    /** 判断计划中是否还有待执行的步骤 */
    public boolean hasMoreSteps() {
        return plan != null && currentStepIndex < plan.size();
    }

    /** 获取当前待执行步骤，若已无步骤则返回 null */
    public PlanStep currentStep() {
        if (!hasMoreSteps()) return null;
        return plan.get(currentStepIndex);
    }

    /** 推进到下一个步骤（由 SupervisorAgent 在每步执行后调用） */
    public void advanceStep() {
        currentStepIndex++;
    }

    /** 将工具执行结果写入证据表（key=步骤标识，value=工具返回数据） */
    public void addEvidence(String key, Object value) {
        evidence.put(key, value);
    }
}

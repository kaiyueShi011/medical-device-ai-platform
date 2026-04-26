package com.medops.agent.reflection;

import com.medops.agent.fsm.AgentContext;
import com.medops.agent.planner.PlanStep;
import com.medops.common.enums.AgentState;
import com.medops.common.enums.RiskLevel;
import com.medops.llm.model.ChatMessage;
import com.medops.llm.model.ChatRequest;
import com.medops.llm.model.ChatResponse;
import com.medops.llm.routing.LLMRouter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 反思引擎 —— 实现 ReAct（Reasoning + Acting）框架中的 Reasoning 部分。
 *
 * <p>两个核心功能：
 * <ol>
 *   <li>{@link #reflect}：步骤执行后，让 LLM 评估已收集的证据，决定是继续/完成/失败</li>
 *   <li>{@link #isHighRiskStepSafe}：高风险步骤执行前的安全检查（规则校验）</li>
 * </ol>
 *
 * <p>设计优化：低风险步骤跳过 LLM 反思（直接返回 CONTINUE），
 * 减少不必要的 LLM 调用，降低延迟和成本。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ReflectionEngine {

    private final LLMRouter llmRouter; // LLM 调用（仅在关键节点使用，非每步都调用）

    // 反思 Agent 的系统提示词：只返回三个关键词之一，格式严格
    private static final String REFLECTION_SYSTEM_PROMPT = """
            你是一个医疗设备运维诊断系统的自检Agent。
            根据已收集的诊断证据，判断当前状态：
            1. CONTINUE: 继续执行计划中的下一步
            2. DONE: 已有足够信息得出诊断结论，可以结束
            3. FAILED: 诊断失败或遇到无法解决的问题

            只返回以上三个关键词之一，不要有其他内容。
            """;

    /**
     * 步骤后反思：基于已执行步骤的结果，决定是继续执行、完成诊断还是标记失败。
     *
     * <p>三层决策策略（由快到慢）：
     * <ol>
     *   <li>规则快捷路径：无更多步骤 → DONE（无需 LLM）</li>
     *   <li>低风险跳过：下一步为低风险且计划剩余步骤 >2 → CONTINUE（无需 LLM）</li>
     *   <li>LLM 反思：关键节点（高风险前、计划末尾）→ 调用 LLM 做综合判断</li>
     * </ol>
     */
    public ReflectionResult reflect(AgentContext context) {
        // ── 快捷路径 1：无更多步骤，已完成所有计划工具调用 ────────────────
        if (!context.hasMoreSteps()) {
            return ReflectionResult.done();
        }

        // ── 快捷路径 2：低风险步骤序列跳过 LLM 反思 ──────────────────────
        // 若下一步是低风险工具且计划还有多个步骤，直接继续（避免每步都调 LLM）
        PlanStep nextStep = context.currentStep();
        if (nextStep != null && nextStep.getRiskLevel() == RiskLevel.NONE
                && context.getPlan().size() - context.getCurrentStepIndex() > 2) {
            return ReflectionResult.continueExecution(); // 低风险，直接继续
        }

        // ── LLM 反思：关键决策节点 ─────────────────────────────────────────
        // 在高风险操作前、计划即将结束时，让 LLM 综合评估证据质量
        try {
            String prompt = buildReflectionPrompt(context);
            ChatResponse response = llmRouter.chat(ChatRequest.builder()
                    .systemPrompt(REFLECTION_SYSTEM_PROMPT)
                    .message(ChatMessage.builder().role(ChatMessage.Role.USER).content(prompt).build())
                    .temperature(0.0) // temperature=0 确保决策确定性，不引入随机性
                    .maxTokens(20)    // 只需要一个关键词，20 token 足够
                    .build());

            // 将 LLM 输出的关键词（CONTINUE/DONE/FAILED）映射为 ReflectionResult
            String decision = response.getContent().trim().toUpperCase();
            log.debug("Reflection decision for session {}: {}", context.getSessionId(), decision);
            return switch (decision) {
                case "DONE" -> ReflectionResult.done();
                case "FAILED" -> ReflectionResult.failed("Reflection determined diagnosis failed");
                default -> ReflectionResult.continueExecution(); // CONTINUE 或无法识别的输出均继续
            };
        } catch (Exception e) {
            // LLM 调用失败时降级为继续执行（保持系统可用性优先）
            log.warn("Reflection LLM failed, defaulting to CONTINUE: {}", e.getMessage());
            return ReflectionResult.continueExecution();
        }
    }

    /**
     * 高风险步骤执行前安全检查（防止因参数错误导致危险操作）。
     * 当前检查：参数非空（防止空参数意外触发设备操作）。
     * 生产环境可扩展：检查维护窗口、设备重要性等级、操作影响范围等。
     */
    public boolean isHighRiskStepSafe(AgentContext context, PlanStep step) {
        // 高风险工具必须携带明确参数，空参数拒绝执行（防止误操作）
        if (step.getParams() == null || step.getParams().isEmpty()) {
            log.warn("High-risk step {} has no params - blocking", step.getToolName());
            return false;
        }
        // 此处可扩展更多安全检查：维护窗口校验、设备黑名单、影响范围评估等
        log.info("High-risk step {} passed pre-execution check", step.getToolName());
        return true;
    }

    /** 构建反思提示词：包含故障描述、已执行步骤结果和剩余步骤数量 */
    private String buildReflectionPrompt(AgentContext context) {
        StringBuilder sb = new StringBuilder();
        sb.append("故障描述: ").append(context.getUserMessage()).append("\n\n");
        sb.append("已执行步骤结果:\n");
        // 汇总所有工具执行摘要，让 LLM 评估证据是否充分
        context.getToolResultSummaries().forEach(s -> sb.append("- ").append(s).append("\n"));
        sb.append("\n剩余待执行步骤数: ").append(context.getPlan().size() - context.getCurrentStepIndex());
        return sb.toString();
    }

    /**
     * 反思结果值对象：封装下一步状态和可选的失败消息。
     * 使用 record 确保不可变性，工厂方法提供语义清晰的创建方式。
     */
    public record ReflectionResult(AgentState nextState, String message) {
        /** 工厂方法：继续执行下一步 */
        public static ReflectionResult continueExecution() {
            return new ReflectionResult(AgentState.EXECUTING, null);
        }
        /** 工厂方法：诊断完成，可生成结论 */
        public static ReflectionResult done() {
            return new ReflectionResult(AgentState.DONE, null);
        }
        /** 工厂方法：诊断失败，附带失败原因 */
        public static ReflectionResult failed(String msg) {
            return new ReflectionResult(AgentState.FAILED, msg);
        }
        public boolean shouldContinue() { return nextState == AgentState.EXECUTING; }
        public boolean isDone() { return nextState == AgentState.DONE; }
    }
}

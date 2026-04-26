package com.medops.agent.router;

import com.medops.agent.fsm.AgentContext;
import com.medops.common.enums.AgentState;
import com.medops.llm.model.ChatMessage;
import com.medops.llm.model.ChatRequest;
import com.medops.llm.model.ChatResponse;
import com.medops.llm.routing.LLMRouter;
import com.medops.security.guardrail.GuardrailChain;
import com.medops.security.guardrail.GuardrailResult;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 路由 Agent —— 诊断流程的第一道决策关卡。
 *
 * <p>两个职责：
 * <ol>
 *   <li><b>安全验证</b>：通过 GuardrailChain 检测提示词注入和敏感数据</li>
 *   <li><b>意图路由</b>：让 LLM 判断请求应该走 AI诊断、传统工单还是人工升级</li>
 * </ol>
 *
 * <p>路由决策：
 * <ul>
 *   <li>AI_AGENT → AgentState.PLANNING（进入 AI 诊断流程）</li>
 *   <li>TRADITIONAL_UI → AgentState.TRADITIONAL_UI（引导用户走传统工单）</li>
 *   <li>HUMAN_ESCALATION → AgentState.FAILED（标记需人工介入）</li>
 * </ul>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RouterAgent {

    private final LLMRouter llmRouter;         // LLM 调用（意图分类）
    private final GuardrailChain guardrailChain; // 输入安全护栏链

    // 路由意图分类提示词：要求 LLM 只返回三个关键词之一，格式严格
    private static final String ROUTER_SYSTEM_PROMPT = """
            你是一个医疗设备运维诊断系统的路由Agent。
            根据用户输入，判断应该：
            1. AI_AGENT: 使用AI Agent进行智能诊断（适合故障排查、告警分析、知识检索）
            2. TRADITIONAL_UI: 引导用户使用传统工单系统（适合常规工单提交、配置修改申请）
            3. HUMAN_ESCALATION: 直接升级给人工处理（适合紧急情况、高风险操作请求）

            只返回以上三个关键词之一，不要有其他内容。
            """;

    /**
     * 验证输入并确定路由决策，返回下一个 AgentState。
     *
     * @param context Agent 上下文（提取 userMessage 做安全检查和意图分类）
     * @return 下一步状态：PLANNING/TRADITIONAL_UI/FAILED
     */
    public AgentState route(AgentContext context) {
        String userMessage = context.getUserMessage();

        // ── 第一步：安全护栏验证（提示词注入 + 敏感数据检测）────────────────
        GuardrailResult guardrailResult = guardrailChain.validate(userMessage);
        if (!guardrailResult.passed()) {
            // 护栏拦截：记录日志，标记 FAILED 状态（不继续后续流程）
            log.warn("Guardrail blocked input for session {}: {}", context.getSessionId(), guardrailResult.detail());
            context.setErrorMessage("Input blocked by security guardrail: " + guardrailResult.violationType());
            return AgentState.FAILED;
        }

        // ── 第二步：LLM 意图路由分类 ──────────────────────────────────────
        try {
            ChatRequest request = ChatRequest.builder()
                    .systemPrompt(ROUTER_SYSTEM_PROMPT)
                    .message(ChatMessage.builder()
                            .role(ChatMessage.Role.USER)
                            .content("用户输入: " + userMessage)
                            .build())
                    .temperature(0.0)  // temperature=0 确保分类结果确定性
                    .maxTokens(20)     // 只需要一个关键词，20 token 足够
                    .build();

            ChatResponse response = llmRouter.chat(request);
            String decision = response.getContent().trim().toUpperCase();
            log.info("Router decision for session {}: {}", context.getSessionId(), decision);

            return switch (decision) {
                case "TRADITIONAL_UI" -> AgentState.TRADITIONAL_UI; // 走传统工单
                // 人工升级：映射为 FAILED 状态，由上层附加特殊提示消息
                case "HUMAN_ESCALATION" -> AgentState.FAILED;
                // AI_AGENT 或无法识别的输出（安全降级：默认进入 AI 诊断流程）
                default -> AgentState.PLANNING;
            };
        } catch (Exception e) {
            // LLM 调用失败时，安全降级为 PLANNING（让 AI 尝试诊断，比拒绝服务更好）
            log.warn("Router LLM call failed, defaulting to PLANNING: {}", e.getMessage());
            return AgentState.PLANNING;
        }
    }
}

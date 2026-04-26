package com.medops.agent.planner;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.medops.agent.fsm.AgentContext;
import com.medops.common.enums.RiskLevel;
import com.medops.llm.model.ChatMessage;
import com.medops.llm.model.ChatRequest;
import com.medops.llm.model.ChatResponse;
import com.medops.llm.routing.LLMRouter;
import com.medops.tool.registry.ToolDefinitionEntry;
import com.medops.tool.registry.ToolRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.stream.Collectors;

/**
 * 计划生成 Agent —— 将故障描述转换为具体的工具调用序列。
 *
 * <p>工作原理：将可用工具列表、故障描述、知识库上下文拼入提示词，
 * 让 LLM 输出 JSON 格式的执行计划，再解析为 {@link PlanStep} 列表。
 *
 * <p>设计原则：优先使用低风险只读工具（查询），最后才考虑高风险修复操作，
 * 最多 {@link #MAX_STEPS} 步防止计划过长。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PlannerAgent {

    private final LLMRouter llmRouter;       // LLM 调用路由（含故障转移）
    private final ToolRegistry toolRegistry; // 工具注册表（提供可用工具列表）
    private final ObjectMapper objectMapper; // 解析 LLM 返回的 JSON 计划

    // 单次诊断最多生成 8 步（防止 LLM 生成过长计划，增加无谓调用）
    private static final int MAX_STEPS = 8;

    // 计划生成提示词模板：告知 LLM 可用工具和输出格式（纯 JSON，不要 Markdown 解释）
    private static final String PLANNER_SYSTEM_PROMPT = """
            你是一个医疗设备运维诊断系统的计划生成Agent。
            根据用户的故障描述，生成一个结构化的诊断执行计划。

            规则：
            1. 每个步骤必须使用下方列出的可用工具之一
            2. 优先使用只读/查询类工具（风险低），最后才考虑修复类工具
            3. 最多%d个步骤
            4. 每个步骤参数必须是具体的值，不能用占位符

            可用工具：
            %s

            请以如下JSON数组格式返回计划（只返回JSON，不要有任何解释）：
            [
              {
                "stepNo": 1,
                "toolName": "get_device_status",
                "params": {"device_id": "具体设备ID"},
                "description": "查询设备状态",
                "riskLevel": "NONE"
              }
            ]
            """;

    /**
     * 生成诊断执行计划。
     *
     * @param context    Agent 上下文（含设备 ID、故障描述等）
     * @param ragContext 知识库检索结果（帮助 LLM 了解历史案例和操作规程）
     * @return 有序的计划步骤列表（已按 stepNo 排序）
     */
    public List<PlanStep> plan(AgentContext context, String ragContext) {
        // 将所有注册工具格式化为可读描述，注入提示词
        String toolsDesc = buildToolsDescription();
        String systemPrompt = String.format(PLANNER_SYSTEM_PROMPT, MAX_STEPS, toolsDesc);

        String userPrompt = buildUserPrompt(context, ragContext);

        try {
            ChatRequest request = ChatRequest.builder()
                    .systemPrompt(systemPrompt)
                    .message(ChatMessage.builder().role(ChatMessage.Role.USER).content(userPrompt).build())
                    .temperature(0.1) // 低 temperature 确保计划输出稳定、格式规范
                    .maxTokens(2048)  // 最多 8 步计划，2048 token 足够
                    .build();

            ChatResponse response = llmRouter.chat(request);
            // 解析 LLM 返回的 JSON（可能包含 Markdown 代码块，需要清理）
            List<PlanStep> steps = parsePlanFromJson(response.getContent());
            log.info("Planner generated {} steps for session {}", steps.size(), context.getSessionId());
            return steps;
        } catch (Exception e) {
            log.error("Planner failed for session {}: {}", context.getSessionId(), e.getMessage());
            // LLM 规划失败时降级：返回最基础的设备状态查询计划，保证系统不完全失效
            return buildFallbackPlan(context);
        }
    }

    /** 构建用户提示词：故障描述 + 设备信息 + 知识库上下文 */
    private String buildUserPrompt(AgentContext context, String ragContext) {
        StringBuilder sb = new StringBuilder();
        sb.append("故障描述: ").append(context.getUserMessage()).append("\n");
        if (context.getDeviceId() != null) {
            sb.append("设备ID: ").append(context.getDeviceId()).append("\n");
        }
        if (context.getAlertId() != null) {
            sb.append("告警ID: ").append(context.getAlertId()).append("\n");
        }
        // 附加知识库上下文（历史案例、操作手册），帮助 LLM 生成更准确的计划
        if (ragContext != null && !ragContext.isBlank()) {
            sb.append("\n参考知识:\n").append(ragContext);
        }
        return sb.toString();
    }

    /** 将注册表中所有工具格式化为可读描述，供 LLM 参考选择 */
    private String buildToolsDescription() {
        return toolRegistry.getAllTools().stream()
                .map(t -> String.format("- %s: %s [风险: %s, 需审批: %s]",
                        t.getName(), t.getDescription(), t.getRiskLevel(), t.isRequiresApproval()))
                .collect(Collectors.joining("\n"));
    }

    /**
     * 解析 LLM 返回的 JSON 计划，过滤掉不存在的工具引用。
     * LLM 可能幻觉出不存在的工具名，通过 toolRegistry.exists() 校验过滤。
     */
    @SuppressWarnings("unchecked")
    private List<PlanStep> parsePlanFromJson(String content) throws Exception {
        // 清理 Markdown 代码块标记（如 ```json ... ```）
        String json = content.trim();
        if (json.contains("```")) {
            json = json.replaceAll("```json\\s*", "").replaceAll("```\\s*", "").trim();
        }
        List<Map<String, Object>> rawSteps = objectMapper.readValue(json,
                new TypeReference<List<Map<String, Object>>>() {});

        List<PlanStep> steps = new ArrayList<>();
        for (Map<String, Object> raw : rawSteps) {
            String toolName = (String) raw.get("toolName");
            // 跳过 LLM 幻觉出的不存在工具（防止后续执行时报错）
            if (!toolRegistry.exists(toolName)) {
                log.warn("Planner referenced unknown tool '{}', skipping", toolName);
                continue;
            }
            ToolDefinitionEntry tool = toolRegistry.getTool(toolName).orElseThrow();
            Map<String, Object> params = raw.containsKey("params")
                    ? (Map<String, Object>) raw.get("params") : Map.of();

            steps.add(PlanStep.builder()
                    .stepId(UUID.randomUUID().toString())
                    .stepNo(((Number) raw.getOrDefault("stepNo", steps.size() + 1)).intValue())
                    .toolName(toolName)
                    .params(params)
                    // 从注册表中取权限设置（不信任 LLM 的 riskLevel 字段，以防绕过）
                    .riskLevel(tool.getRiskLevel())
                    .requiresApproval(tool.isRequiresApproval())
                    .description((String) raw.getOrDefault("description", ""))
                    .build());

            if (steps.size() >= MAX_STEPS) break; // 超过最大步数时截断
        }
        return steps;
    }

    /**
     * 降级计划：LLM 规划失败时的保底方案。
     * 仅执行设备状态查询和告警列表查询（纯只读，安全无风险）。
     */
    private List<PlanStep> buildFallbackPlan(AgentContext context) {
        List<PlanStep> steps = new ArrayList<>();
        if (context.getDeviceId() != null) {
            steps.add(PlanStep.builder()
                    .stepId(UUID.randomUUID().toString()).stepNo(1)
                    .toolName("get_device_status")
                    .params(Map.of("device_id", context.getDeviceId()))
                    .riskLevel(RiskLevel.NONE).requiresApproval(false)
                    .description("查询设备状态（降级计划）")
                    .build());
            steps.add(PlanStep.builder()
                    .stepId(UUID.randomUUID().toString()).stepNo(2)
                    .toolName("list_alerts")
                    .params(Map.of("device_id", context.getDeviceId()))
                    .riskLevel(RiskLevel.NONE).requiresApproval(false)
                    .description("查询活跃告警（降级计划）")
                    .build());
        }
        return steps;
    }
}

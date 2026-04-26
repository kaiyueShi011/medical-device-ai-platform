package com.medops.agent;

import com.medops.agent.fsm.AgentContext;
import com.medops.agent.knowledge.KnowledgeAgent;
import com.medops.agent.planner.PlanStep;
import com.medops.agent.planner.PlannerAgent;
import com.medops.agent.router.RouterAgent;
import com.medops.agent.supervisor.SupervisorAgent;
import com.medops.common.dto.AgentRequest;
import com.medops.common.dto.AgentResponse;
import com.medops.common.enums.AgentState;
import com.medops.common.event.AgentStateChangedEvent;
import com.medops.common.util.IdGenerator;
import com.medops.llm.model.ChatMessage;
import com.medops.llm.model.ChatRequest;
import com.medops.llm.model.ChatResponse;
import com.medops.llm.routing.LLMRouter;
import com.medops.memory.MemoryManager;
import com.medops.persistence.entity.AgentPlanStepEntity;
import com.medops.persistence.entity.AgentSessionEntity;
import com.medops.persistence.repository.AgentPlanStepRepository;
import com.medops.persistence.repository.AgentSessionRepository;
import com.medops.audit.metrics.AgentMetrics;
import com.medops.tool.approval.ApprovalGrantedEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Agent 编排器 —— 系统核心调度器。
 *
 * <p>执行流程（六步流水线）：
 * <ol>
 *   <li>路由：判断请求是否需要 AI 诊断，还是走传统工单</li>
 *   <li>知识检索：从知识库获取相关文档片段（RAG）</li>
 *   <li>规划：LLM 生成诊断执行计划（工具调用序列）</li>
 *   <li>执行+监督：SupervisorAgent 按计划逐步调用工具</li>
 *   <li>审批门控：高风险操作等待人工审批后继续</li>
 *   <li>结论合成：汇总工具结果，LLM 生成最终诊断报告</li>
 * </ol>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AgentOrchestrator {

    private final RouterAgent routerAgent;           // 路由决策（AI诊断 vs 传统工单）
    private final KnowledgeAgent knowledgeAgent;     // 知识库检索（RAG）
    private final PlannerAgent plannerAgent;         // 生成执行计划
    private final SupervisorAgent supervisorAgent;   // 监督并执行计划步骤
    private final MemoryManager memoryManager;       // 会话记忆管理（短期+长期）
    private final LLMRouter llmRouter;               // LLM 调用路由（含故障转移）
    private final AgentSessionRepository sessionRepository;     // 会话持久化
    private final AgentPlanStepRepository planStepRepository;   // 计划步骤持久化
    private final IdGenerator idGenerator;           // 生成全局唯一 ID
    private final ApplicationEventPublisher eventPublisher;     // Spring 事件总线（状态变更通知）
    private final AgentMetrics agentMetrics;         // Prometheus 指标埋点

    // 结论合成 Agent 的系统提示词：要求基于证据生成结构化诊断报告
    private static final String SYNTHESIZER_SYSTEM_PROMPT = """
            你是一个医疗设备运维诊断系统的结论合成Agent。
            根据已收集的诊断证据和知识库引用，生成结构化的诊断结论。

            要求：
            1. 结论必须基于工具返回的实际数据，不得推断无依据的结论
            2. 每条关键结论必须标注数据来源（工具名或知识库引用）
            3. 若无法确定根因，明确说明"当前信息不足以确定根因，建议人工介入"
            4. 输出格式：
               【诊断结论】
               [简洁的根因分析和建议措施]

               【数据依据】
               [列出支持结论的证据]
            """;

    /**
     * 主入口：接收诊断请求，驱动六步流水线，返回诊断结果。
     * 使用 @Transactional 确保数据库操作的原子性。
     */
    @Transactional
    public AgentResponse run(AgentRequest request) {
        // 复用已有会话 ID，否则生成新的（支持多轮对话续接）
        String sessionId = request.getSessionId() != null
                ? request.getSessionId() : idGenerator.generateSessionId();
        String traceId = idGenerator.generateTraceId(); // 全链路追踪 ID

        long runStartMs = System.currentTimeMillis(); // 记录开始时间用于耗时统计
        log.info("Agent run start: session={} trace={} device={}", sessionId, traceId, request.getDeviceId());

        // 创建数据库会话记录，便于后续查询和状态追踪
        AgentSessionEntity session = createSession(sessionId, traceId, request);

        // 构建 AgentContext：贯穿整个执行流程的上下文对象，携带所有状态信息
        AgentContext context = AgentContext.builder()
                .sessionId(sessionId)
                .traceId(traceId)
                .userId(request.getUserId())
                .deviceId(request.getDeviceId())
                .alertId(request.getAlertId())
                .userMessage(request.getUserMessage())
                .startedAt(Instant.now())
                .build();

        // 将用户消息写入 Redis 短期记忆，供后续 LLM 调用时作为对话历史
        memoryManager.addUserMessage(sessionId, request.getUserMessage());

        try {
            // ── 步骤 1：路由决策 ──────────────────────────────────────────
            // RouterAgent 分析请求，决定走 AI 诊断流程还是传统工单
            context.setState(AgentState.ROUTING);
            AgentState routeDecision = routerAgent.route(context);
            updateSessionState(session, routeDecision);

            // 若判定为传统工单场景，直接返回，不进入 AI 诊断流程
            if (routeDecision == AgentState.TRADITIONAL_UI) {
                return AgentResponse.builder()
                        .sessionId(sessionId).traceId(traceId)
                        .finalState(AgentState.TRADITIONAL_UI)
                        .conclusion("此请求建议通过传统工单系统处理。")
                        .build();
            }

            if (routeDecision == AgentState.FAILED) {
                return buildFailedResponse(context, session);
            }

            // ── 步骤 2：知识检索（RAG） ────────────────────────────────────
            // 向量检索 + BM25 混合召回，获取相关知识库文档片段
            KnowledgeAgent.KnowledgeContext knowledgeContext = knowledgeAgent.retrieve(context);

            // ── 步骤 3：生成执行计划 ──────────────────────────────────────
            // PlannerAgent 根据故障描述和知识库内容，生成工具调用序列
            context.setState(AgentState.PLANNING);
            updateSessionState(session, AgentState.PLANNING);
            List<PlanStep> plan = plannerAgent.plan(context, knowledgeContext.combined());

            if (plan.isEmpty()) {
                // LLM 无法生成有效计划时，返回建议人工介入
                context.setConclusion("无法生成诊断计划，建议人工排查。");
                context.setState(AgentState.DONE);
                return buildResponse(context, session);
            }

            // ── 步骤 4：执行 + 监督 ────────────────────────────────────────
            // SupervisorAgent 逐步执行计划中的工具调用，并监控执行质量
            AgentState finalState = supervisorAgent.supervise(context, plan);
            updateSessionState(session, finalState);

            // ── 步骤 5：处理审批等待 ──────────────────────────────────────
            // 遇到高风险操作时暂停，等待管理员在控制台审批后再继续
            if (finalState == AgentState.APPROVAL_WAIT) {
                return AgentResponse.builder()
                        .sessionId(sessionId).traceId(traceId)
                        .finalState(AgentState.APPROVAL_WAIT)
                        .conclusion("高风险操作等待人工审批。")
                        .requiresApproval(true)
                        .approvalTaskId(context.getPendingApprovalTaskId())
                        .citations(context.getCitations())
                        .build();
            }

            // ── 步骤 6：综合结论 ──────────────────────────────────────────
            // 所有工具执行完毕后，让 LLM 汇总证据生成最终诊断报告
            if (finalState == AgentState.DONE) {
                String conclusion = synthesizeConclusion(context, knowledgeContext);
                context.setConclusion(conclusion);
                // 将结论写入记忆，支持后续多轮对话
                memoryManager.addAssistantMessage(sessionId, conclusion);
            }

            AgentResponse resp = buildResponse(context, session);
            // 记录本次 Agent 运行耗时到 Prometheus 指标
            agentMetrics.recordAgentRun(finalState.name(), System.currentTimeMillis() - runStartMs);
            return resp;

        } catch (Exception e) {
            log.error("Agent execution failed for session {}: {}", sessionId, e.getMessage(), e);
            context.setState(AgentState.FAILED);
            context.setErrorMessage(e.getMessage());
            updateSessionState(session, AgentState.FAILED);
            agentMetrics.recordAgentRun(AgentState.FAILED.name(), System.currentTimeMillis() - runStartMs);
            return buildFailedResponse(context, session);
        }
    }

    /**
     * 监听审批通过事件，重建 AgentContext 并从中断处恢复执行。
     * 审批流程：高风险工具触发审批 → 管理员在控制台操作 → 发布 ApprovalGrantedEvent → 此方法恢复执行
     */
    @EventListener
    public void onApprovalGranted(ApprovalGrantedEvent event) {
        log.info("审批通过，恢复会话执行: session={} approvalId={} tool={}",
                event.sessionId(), event.approvalId(), event.toolName());

        // 从数据库加载原始会话，获取设备/用户等上下文信息
        AgentSessionEntity session = sessionRepository.findById(event.sessionId()).orElse(null);
        if (session == null) {
            log.warn("审批恢复失败：找不到会话 {}", event.sessionId());
            return;
        }

        // 加载该会话所有计划步骤（含已执行和未执行的）
        List<AgentPlanStepEntity> allSteps =
                planStepRepository.findBySessionIdOrderByStepNo(event.sessionId());
        if (allSteps.isEmpty()) {
            log.warn("审批恢复失败：会话 {} 无计划步骤", event.sessionId());
            return;
        }

        // 找到第一个未完成步骤的索引（即中断点，从此处恢复执行）
        int resumeIndex = 0;
        for (int i = 0; i < allSteps.size(); i++) {
            if ("DONE".equals(allSteps.get(i).getStatus())) {
                resumeIndex = i + 1; // 跳过已完成的步骤
            } else {
                break; // 遇到未完成步骤停止查找
            }
        }

        if (resumeIndex >= allSteps.size()) {
            log.info("会话 {} 所有步骤已完成，无需恢复", event.sessionId());
            return;
        }

        // 重建剩余 PlanStep 列表：首个待执行步骤清除 requiresApproval（已审批通过）
        List<PlanStep> remainingSteps = new ArrayList<>();
        for (int i = resumeIndex; i < allSteps.size(); i++) {
            AgentPlanStepEntity entity = allSteps.get(i);
            remainingSteps.add(PlanStep.builder()
                    .stepId(entity.getId())
                    .stepNo(entity.getStepNo())
                    .toolName(entity.getToolName())
                    .params(entity.getParams())
                    .riskLevel(entity.getRiskLevel())
                    // 首个恢复步骤不再需要审批（i != resumeIndex），其余步骤保留原审批要求
                    .requiresApproval(i != resumeIndex && entity.isRequiresApproval())
                    .description("")
                    .build());
        }

        // 从已完成步骤重建工具结果摘要（最多截取200字，防止上下文溢出）
        List<String> summaries = allSteps.stream()
                .filter(s -> "DONE".equals(s.getStatus()))
                .map(s -> String.format("[步骤%d] %s: %s",
                        s.getStepNo(), s.getToolName(),
                        s.getResult() != null
                                ? s.getResult().toString().substring(
                                        0, Math.min(200, s.getResult().toString().length()))
                                : ""))
                .collect(Collectors.toCollection(ArrayList::new));

        // 重建 AgentContext，注入历史工具执行摘要
        AgentContext context = AgentContext.builder()
                .sessionId(session.getId())
                .traceId(session.getTraceId())
                .userId(session.getUserId())
                .deviceId(session.getDeviceId())
                .alertId(session.getAlertId())
                .userMessage(session.getUserMessage())
                .toolResultSummaries(summaries)
                .startedAt(Instant.now())
                .build();

        try {
            // 从中断点继续执行剩余步骤
            updateSessionState(session, AgentState.EXECUTING);
            AgentState finalState = supervisorAgent.supervise(context, remainingSteps);
            updateSessionState(session, finalState);

            if (finalState == AgentState.DONE) {
                KnowledgeAgent.KnowledgeContext knowledgeContext = knowledgeAgent.retrieve(context);
                String conclusion = synthesizeConclusion(context, knowledgeContext);
                context.setConclusion(conclusion);
                session.setConclusion(conclusion);
                memoryManager.addAssistantMessage(session.getId(), conclusion);
                sessionRepository.save(session);
                log.info("审批恢复执行完成，会话 {} 已生成结论", session.getId());
            }
        } catch (Exception e) {
            log.error("审批后恢复执行失败，会话 {}: {}", event.sessionId(), e.getMessage(), e);
            session.setState(AgentState.FAILED);
            session.setErrorMessage("审批后恢复执行失败: " + e.getMessage());
            sessionRepository.save(session);
            // 通过事件总线通知 WebSocket 层将失败状态推送给前端
            eventPublisher.publishEvent(new AgentStateChangedEvent(
                    session.getId(), AgentState.FAILED, e.getMessage()));
        }
    }

    /**
     * 结论合成：将工具执行证据 + 知识库内容交给 LLM，生成结构化诊断报告。
     * temperature=0.1 以减少 LLM 幻觉，确保结论严格基于证据。
     */
    private String synthesizeConclusion(AgentContext context,
                                         KnowledgeAgent.KnowledgeContext knowledgeContext) {
        try {
            // 将所有工具执行摘要拼接为诊断证据文本
            String evidenceSummary = context.getToolResultSummaries().stream()
                    .collect(Collectors.joining("\n"));
            String userPrompt = String.format(
                    "故障描述: %s\n\n工具执行结果:\n%s\n\n%s",
                    context.getUserMessage(), evidenceSummary, knowledgeContext.combined());

            ChatResponse response = llmRouter.chat(ChatRequest.builder()
                    .systemPrompt(SYNTHESIZER_SYSTEM_PROMPT)
                    .message(ChatMessage.builder().role(ChatMessage.Role.USER).content(userPrompt).build())
                    .temperature(0.1)   // 低 temperature 确保输出稳定、减少随机性
                    .maxTokens(1024)
                    .build());
            return response.getContent();
        } catch (Exception e) {
            log.warn("Conclusion synthesis failed: {}", e.getMessage());
            // 合成失败时降级：直接返回工具执行摘要，避免整个流程失败
            return "诊断已完成，但结论合成失败。请参考工具执行结果: " +
                    String.join("; ", context.getToolResultSummaries());
        }
    }

    /** 在数据库中创建新会话记录，状态初始为 IDLE */
    private AgentSessionEntity createSession(String sessionId, String traceId, AgentRequest request) {
        AgentSessionEntity session = new AgentSessionEntity();
        session.setId(sessionId);
        session.setTraceId(traceId);
        session.setUserId(request.getUserId());
        session.setDeviceId(request.getDeviceId());
        session.setAlertId(request.getAlertId());
        session.setUserMessage(request.getUserMessage());
        session.setState(AgentState.IDLE);
        return sessionRepository.save(session);
    }

    /** 更新会话状态并通过 Spring 事件总线发布状态变更（WebSocket 层监听此事件推送给前端） */
    private void updateSessionState(AgentSessionEntity session, AgentState state) {
        session.setState(state);
        // 终态（DONE/FAILED）时记录完成时间
        if (state == AgentState.DONE || state == AgentState.FAILED) {
            session.setCompletedAt(Instant.now());
        }
        sessionRepository.save(session);
        // 发布状态变更事件，供 WebSocket 层推送给前端实现实时进度展示
        eventPublisher.publishEvent(new AgentStateChangedEvent(session.getId(), state, null));
    }

    /** 构建成功响应对象，包含结论、引用来源和工具执行摘要 */
    private AgentResponse buildResponse(AgentContext context, AgentSessionEntity session) {
        session.setConclusion(context.getConclusion());
        sessionRepository.save(session);
        return AgentResponse.builder()
                .sessionId(context.getSessionId())
                .traceId(context.getTraceId())
                .finalState(context.getState())
                .conclusion(context.getConclusion())
                .citations(context.getCitations())       // 知识库引用来源
                .executedTools(context.getToolResultSummaries()) // 工具执行摘要列表
                .build();
    }

    /** 构建失败响应对象，包含错误信息 */
    private AgentResponse buildFailedResponse(AgentContext context, AgentSessionEntity session) {
        session.setErrorMessage(context.getErrorMessage());
        sessionRepository.save(session);
        return AgentResponse.builder()
                .sessionId(context.getSessionId())
                .traceId(context.getTraceId())
                .finalState(AgentState.FAILED)
                .conclusion("诊断失败: " + context.getErrorMessage())
                .citations(context.getCitations())
                .build();
    }
}

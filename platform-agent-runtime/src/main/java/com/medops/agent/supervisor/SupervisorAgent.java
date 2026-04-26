package com.medops.agent.supervisor;

import com.medops.agent.executor.ExecutorAgent;
import com.medops.agent.fsm.AgentContext;
import com.medops.agent.knowledge.KnowledgeAgent;
import com.medops.agent.planner.PlanStep;
import com.medops.agent.reflection.ReflectionEngine;
import com.medops.common.dto.ToolResult;
import com.medops.common.enums.AgentState;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 监督 Agent —— 驱动"执行 → 反思 → 继续/停止"的迭代循环。
 *
 * <p>执行循环流程（ReAct 模式）：
 * <pre>
 * while (还有步骤 && 未超过最大迭代次数) {
 *   1. 高风险步骤安全检查（ReflectionEngine）
 *   2. 执行当前步骤（ExecutorAgent → ToolExecutor）
 *   3. 若需审批 → 暂停，返回 APPROVAL_WAIT
 *   4. 步骤后反思（ReflectionEngine）→ 继续/完成/失败
 * }
 * </pre>
 *
 * <p>最大迭代次数 {@link #MAX_ITERATIONS} = 10，防止无限循环。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SupervisorAgent {

    private final ExecutorAgent executorAgent;       // 执行单个计划步骤
    private final ReflectionEngine reflectionEngine; // 反思引擎（评估执行结果，决定是否继续）
    private final KnowledgeAgent knowledgeAgent;     // 知识 Agent（反思时可补充召回）

    // 防止 LLM 陷入无限循环的最大迭代次数上限
    private static final int MAX_ITERATIONS = 10;

    /**
     * 运行监督执行循环，直到达到终止状态。
     *
     * @param context Agent 上下文（含计划、设备信息、工具执行结果等）
     * @param plan    待执行的计划步骤列表（由 PlannerAgent 生成）
     * @return 终止状态：DONE（成功完成）、FAILED（失败）、APPROVAL_WAIT（等待审批）
     */
    public AgentState supervise(AgentContext context, List<PlanStep> plan) {
        context.setPlan(plan);
        context.setCurrentStepIndex(0); // 从第一步开始
        context.setState(AgentState.EXECUTING);

        int iterations = 0;
        while (context.hasMoreSteps() && iterations < MAX_ITERATIONS) {
            iterations++;
            PlanStep step = context.currentStep();
            log.info("Supervisor: iteration={} step={}/{} tool={}",
                    iterations, step.getStepNo(), plan.size(), step.getToolName());

            // ── 执行前安全检查（仅高风险步骤）────────────────────────────────
            // ReflectionEngine 综合评估当前证据，判断高风险操作是否满足执行条件
            if (step.isRequiresApproval() && !reflectionEngine.isHighRiskStepSafe(context, step)) {
                context.setState(AgentState.FAILED);
                context.setErrorMessage("High-risk step failed safety check: " + step.getToolName());
                return AgentState.FAILED;
            }

            // ── 执行当前步骤 ──────────────────────────────────────────────
            // ExecutorAgent 负责调用 ToolExecutor，处理参数映射、熔断、超时等
            ToolResult result = executorAgent.executeCurrentStep(context);

            // ── 处理审批等待 ──────────────────────────────────────────────
            // 工具返回 APPROVAL_REQUIRED 时，暂停循环，等待人工审批
            // 审批通过后由 AgentOrchestrator.onApprovalGranted 恢复执行
            if ("APPROVAL_REQUIRED".equals(result.getErrorCode())) {
                context.setState(AgentState.APPROVAL_WAIT);
                log.info("Supervisor: pausing for approval on step {}", step.getToolName());
                return AgentState.APPROVAL_WAIT;
            }

            // 推进到下一步（更新 currentStepIndex）
            context.advanceStep();

            // ── 步骤后反思 ────────────────────────────────────────────────
            if (!result.isSuccess()) {
                log.warn("Step {} failed: {}", step.getToolName(), result.getErrorMessage());
                // 关键步骤（高风险）失败 → 整体失败，不继续执行
                if (step.getRiskLevel().requiresApproval()) {
                    context.setState(AgentState.FAILED);
                    context.setErrorMessage("Critical step failed: " + result.getErrorMessage());
                    return AgentState.FAILED;
                }
                // 非关键步骤失败 → 进入反思，由 ReflectionEngine 决定是否继续
                context.setState(AgentState.REFLECTING);
                ReflectionEngine.ReflectionResult reflection = reflectionEngine.reflect(context);
                if (reflection.isDone()) {
                    context.setState(AgentState.DONE);
                    return AgentState.DONE;
                }
                if (reflection.nextState() == AgentState.FAILED) {
                    context.setState(AgentState.FAILED);
                    context.setErrorMessage(reflection.message());
                    return AgentState.FAILED;
                }
                // 反思结果为继续：回到循环顶部执行下一步
            } else {
                // 步骤成功 → 反思是否已收集到足够证据，可以生成结论了
                context.setState(AgentState.REFLECTING);
                ReflectionEngine.ReflectionResult reflection = reflectionEngine.reflect(context);
                // 反思认为已完成，或计划中没有更多步骤
                if (reflection.isDone() || !context.hasMoreSteps()) {
                    context.setState(AgentState.DONE);
                    return AgentState.DONE;
                }
                context.setState(AgentState.EXECUTING); // 继续执行下一步
            }
        }

        // 超过最大迭代次数：记录警告但仍标记为 DONE（避免无限等待）
        if (iterations >= MAX_ITERATIONS) {
            log.warn("Supervisor: max iterations reached for session {}", context.getSessionId());
        }

        context.setState(AgentState.DONE);
        return AgentState.DONE;
    }
}

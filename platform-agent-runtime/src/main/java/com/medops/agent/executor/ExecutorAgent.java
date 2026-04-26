package com.medops.agent.executor;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.medops.agent.fsm.AgentContext;
import com.medops.agent.planner.PlanStep;
import com.medops.common.dto.ToolResult;
import com.medops.persistence.entity.AgentPlanStepEntity;
import com.medops.persistence.repository.AgentPlanStepRepository;
import com.medops.tool.executor.ToolExecutor;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Map;

/**
 * 执行 Agent —— 负责执行计划中的单个步骤并持久化执行状态。
 *
 * <p>职责：
 * <ol>
 *   <li>将步骤状态持久化为 RUNNING（审批恢复时需要读取步骤状态）</li>
 *   <li>调用 {@link ToolExecutor} 执行工具（含七道安全防线）</li>
 *   <li>将执行结果写回数据库（DONE/FAILED）</li>
 *   <li>成功结果注入 AgentContext 证据表，供 ReflectionEngine 和结论合成使用</li>
 *   <li>处理审批挂起：提取 approvalTaskId 并保存到 context</li>
 * </ol>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ExecutorAgent {

    private final ToolExecutor toolExecutor;                    // 工具执行引擎（七道防线）
    private final AgentPlanStepRepository planStepRepository;   // 步骤状态持久化（PostgreSQL）
    private final ObjectMapper objectMapper;                    // 结果 JSON 序列化

    /**
     * 执行 AgentContext 中当前步骤（由 currentStepIndex 指向）。
     * 状态转换由 SupervisorAgent 根据返回的 ToolResult 决定，不在此处修改。
     *
     * @return ToolResult 执行结果（成功时含数据，失败时含错误码/消息）
     */
    public ToolResult executeCurrentStep(AgentContext context) {
        PlanStep step = context.currentStep();
        if (step == null) {
            return ToolResult.fail("executor", "No current step to execute");
        }

        log.info("Executing step {}/{}: tool={} session={}",
                step.getStepNo(), context.getPlan().size(), step.getToolName(), context.getSessionId());

        // 持久化步骤为 RUNNING 状态，用于：
        // 1. 系统重启后查询步骤进度
        // 2. 审批恢复时定位中断点
        AgentPlanStepEntity stepEntity = buildOrUpdateStepEntity(step, context.getSessionId(), "RUNNING");
        planStepRepository.save(stepEntity);

        // 调用工具执行引擎（经过权限、限流、幂等、审批、熔断等七道防线）
        ToolResult result = toolExecutor.execute(
                step.getToolName(), step.getParams(),
                context.getSessionId(), context.getTraceId());

        // 更新步骤最终状态（DONE=成功，FAILED=失败）
        stepEntity.setStatus(result.isSuccess() ? "DONE" : "FAILED");
        stepEntity.setCompletedAt(Instant.now());
        // 将工具返回数据序列化为 JSON 存入数据库（审批恢复时重建上下文用）
        if (result.getData() != null) {
            try {
                stepEntity.setResult(objectMapper.convertValue(
                        Map.of("data", result.getData(), "success", result.isSuccess()),
                        objectMapper.getTypeFactory().constructMapType(Map.class, String.class, Object.class)));
            } catch (Exception e) {
                log.warn("Could not serialize step result: {}", e.getMessage());
            }
        }
        if (!result.isSuccess()) {
            stepEntity.setErrorMessage(result.getErrorMessage());
        }
        planStepRepository.save(stepEntity);

        // 成功结果注入 AgentContext 证据表：
        // - addEvidence：供 ReflectionEngine 判断是否已有足够证据
        // - getToolResultSummaries：供结论合成 LLM 汇总所有工具执行摘要
        if (result.isSuccess() && result.getData() != null) {
            context.addEvidence("step_" + step.getStepNo() + "_" + step.getToolName(), result.getData());
            context.getToolResultSummaries().add(
                    String.format("[步骤%d] %s: %s", step.getStepNo(), step.getToolName(),
                            summarize(result.getData()))); // 截断长输出，防止 LLM 上下文溢出
        }

        // 审批等待处理：从工具结果元数据中提取审批 ID，保存到 context
        // AgentOrchestrator 根据此 ID 构建 APPROVAL_WAIT 响应并返回给前端
        if ("APPROVAL_REQUIRED".equals(result.getErrorCode())) {
            String approvalId = extractApprovalId(result);
            context.setPendingApprovalTaskId(approvalId);
            step.setEntityId(stepEntity.getId()); // 关联数据库实体 ID，便于审批恢复时查找
        }

        return result;
    }

    /** 构建计划步骤数据库实体（每次执行前重建，确保字段最新） */
    private AgentPlanStepEntity buildOrUpdateStepEntity(PlanStep step, String sessionId, String status) {
        AgentPlanStepEntity entity = new AgentPlanStepEntity();
        entity.setId(step.getStepId());
        entity.setSessionId(sessionId);
        entity.setStepNo(step.getStepNo());
        entity.setToolName(step.getToolName());
        entity.setParams(step.getParams());         // 工具调用参数（JSON 存储）
        entity.setRiskLevel(step.getRiskLevel());   // 风险等级（NONE/LOW/HIGH/CRITICAL）
        entity.setRequiresApproval(step.isRequiresApproval());
        entity.setStatus(status);
        entity.setStartedAt(Instant.now());
        return entity;
    }

    /** 截断过长的工具结果摘要（最多 200 字符），防止工具结果摘要列表超出 LLM 上下文窗口 */
    private String summarize(Object data) {
        if (data == null) return "null";
        String str = data.toString();
        return str.length() > 200 ? str.substring(0, 200) + "..." : str;
    }

    /** 从工具结果元数据中提取审批任务 ID（由 ApprovalWorkflow.requestApproval 写入） */
    private String extractApprovalId(ToolResult result) {
        if (result.getMetadata() != null) {
            Object id = result.getMetadata().get("approvalTaskId");
            return id != null ? id.toString() : null;
        }
        return null;
    }
}

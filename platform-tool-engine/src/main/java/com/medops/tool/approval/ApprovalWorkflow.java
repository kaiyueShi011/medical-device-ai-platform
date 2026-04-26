package com.medops.tool.approval;

import com.medops.common.dto.ToolResult;
import com.medops.common.enums.ApprovalStatus;
import com.medops.common.enums.RiskLevel;
import com.medops.common.util.IdGenerator;
import com.medops.persistence.entity.ApprovalTaskEntity;
import com.medops.persistence.repository.ApprovalTaskRepository;
import com.medops.security.rbac.RbacService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 人工审批工作流 —— 高风险操作的安全门控机制。
 *
 * <p>审批流程：
 * <ol>
 *   <li>Agent 遇到高风险工具 → 调用 {@link #requestApproval} 创建审批任务</li>
 *   <li>Agent 状态转为 APPROVAL_WAIT，等待人工决策</li>
 *   <li>管理员在控制台审批（批准/拒绝）→ 调用 {@link #decide}</li>
 *   <li>批准时发布 {@link ApprovalGrantedEvent}，触发 AgentOrchestrator 从中断点恢复</li>
 * </ol>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ApprovalWorkflow {

    private final ApprovalTaskRepository approvalTaskRepository; // 审批任务持久化（PostgreSQL）
    private final RbacService rbacService;         // 获取当前操作者信息
    private final IdGenerator idGenerator;         // 生成唯一审批 ID
    private final ApplicationEventPublisher eventPublisher; // 发布审批通过事件

    /**
     * 创建审批任务，让 Agent 进入等待状态。
     * 返回 APPROVAL_REQUIRED 错误结果，AgentOrchestrator 识别后切换为 APPROVAL_WAIT 状态。
     *
     * @param toolName  需要审批的工具名称
     * @param params    工具调用参数（审批页面展示给管理员查看）
     * @param sessionId 当前会话 ID（审批通过后用于恢复执行）
     * @param riskLevel 风险等级（HIGH/CRITICAL，决定审批提示的紧急程度）
     */
    public ToolResult requestApproval(String toolName, Map<String, Object> params,
                                      String sessionId, RiskLevel riskLevel) {
        String approvalId = idGenerator.generateId("appr");

        // 构建审批任务实体并持久化，确保系统重启后审批状态不丢失
        ApprovalTaskEntity task = new ApprovalTaskEntity();
        task.setId(approvalId);
        task.setSessionId(sessionId);   // 关联会话，审批通过后凭此恢复执行
        task.setToolName(toolName);
        task.setParams(params);         // 保存参数供管理员审阅（JSON 存储）
        task.setRiskLevel(riskLevel);
        task.setStatus(ApprovalStatus.PENDING); // 初始状态：待审批
        task.setRequester(rbacService.currentUserId()); // 记录申请人
        task.setExpiresAt(Instant.now().plusSeconds(3600)); // 审批任务 1 小时后过期失效

        approvalTaskRepository.save(task);
        log.info("Approval task created: {} for tool={} session={}", approvalId, toolName, sessionId);

        // 返回特殊的 APPROVAL_REQUIRED 错误结果
        // AgentOrchestrator 判断到此错误码后，会切换状态为 APPROVAL_WAIT 并中断执行
        return ToolResult.builder()
                .success(false)
                .toolName(toolName)
                .errorCode("APPROVAL_REQUIRED")
                .errorMessage("High-risk action requires human approval. ApprovalId: " + approvalId)
                .metadata(Map.of("approvalTaskId", approvalId, "status", "PENDING"))
                .executedAt(Instant.now())
                .build();
    }

    /**
     * 处理管理员的审批决定（批准或拒绝）。
     * 批准时发布 ApprovalGrantedEvent，触发 AgentOrchestrator.onApprovalGranted 恢复执行。
     *
     * @param approvalId   审批任务 ID
     * @param approved     true=批准，false=拒绝
     * @param approver     审批人用户名
     * @param rejectReason 拒绝原因（approved=false 时填写）
     */
    public void decide(String approvalId, boolean approved, String approver, String rejectReason) {
        ApprovalTaskEntity task = approvalTaskRepository.findById(approvalId)
                .orElseThrow(() -> new IllegalArgumentException("Approval task not found: " + approvalId));

        // 防止重复审批（已批准/拒绝的任务不可再次操作）
        if (task.getStatus() != ApprovalStatus.PENDING) {
            throw new IllegalStateException("Approval task " + approvalId + " is not pending");
        }

        // 更新审批结果
        task.setStatus(approved ? ApprovalStatus.APPROVED : ApprovalStatus.REJECTED);
        task.setApprover(approver);
        task.setRejectReason(rejectReason);
        task.setDecidedAt(Instant.now()); // 记录决策时间用于审计
        approvalTaskRepository.save(task);

        log.info("Approval task {} decided: {} by {}", approvalId,
                approved ? "APPROVED" : "REJECTED", approver);

        if (approved) {
            // 发布审批通过事件，AgentOrchestrator 监听此事件后从中断点恢复执行
            eventPublisher.publishEvent(new ApprovalGrantedEvent(
                    task.getSessionId(), approvalId, task.getToolName(), task.getParams()));
        }
        // 拒绝时不发布事件，Agent 保持 APPROVAL_WAIT 状态，由前端展示拒绝原因
    }

    /** 查询所有待审批任务（管理员控制台展示用，按创建时间降序） */
    public List<ApprovalTaskEntity> listPending() {
        return approvalTaskRepository.findByStatusOrderByCreatedAtDesc(ApprovalStatus.PENDING);
    }

    /** 查询所有审批任务（包含历史记录，用于审计查询） */
    public List<ApprovalTaskEntity> listAll() {
        return approvalTaskRepository.findAllByOrderByCreatedAtDesc();
    }

    /** 根据 ID 查询单个审批任务（前端轮询审批状态时调用） */
    public Optional<ApprovalTaskEntity> findById(String approvalId) {
        return approvalTaskRepository.findById(approvalId);
    }
}

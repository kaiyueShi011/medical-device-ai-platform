package com.medops.tool.approval;

import java.util.Map;

/**
 * 审批通过事件 —— 管理员批准高风险操作后发布的领域事件。
 *
 * <p>事件流：
 * ApprovalWorkflow.decide(approved=true) → publishEvent(ApprovalGrantedEvent)
 * → AgentOrchestrator.onApprovalGranted() → 重建上下文，继续执行剩余步骤
 *
 * <p>使用 Java record 确保事件对象不可变（发布后不能被修改），
 * 符合领域事件设计原则。
 */
public record ApprovalGrantedEvent(
        String sessionId,          // 待恢复的会话 ID（AgentOrchestrator 根据此查询会话记录）
        String approvalId,         // 审批任务 ID（用于日志追踪）
        String toolName,           // 被审批通过的工具名称（日志追踪用）
        Map<String, Object> params // 工具调用参数（审批通过后直接使用此参数执行工具）
) {}

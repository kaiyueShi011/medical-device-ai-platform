package com.medops.api.controller;

import com.medops.audit.AuditEvent;
import com.medops.audit.AuditLogger;
import com.medops.persistence.entity.ApprovalTaskEntity;
import com.medops.security.rbac.RbacService;
import com.medops.tool.approval.ApprovalWorkflow;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * ApprovalController —— Human-in-the-Loop 审批任务的 REST 管理端点。
 *
 * <p>当 AI Agent 遇到高风险操作（如发送维修指令、修改设备参数）时，
 * 会暂停执行并创建一个待审批任务。本控制器允许授权用户（审批员/工程师）
 * 查看待处理任务并做出通过或拒绝决定，决定结果通过 ApprovalWorkflow 驱动 Agent 继续或终止。
 * 每次审批决定都写入审计日志，满足监管机构对高风险 AI 操作人工干预的追溯要求。
 */
@Slf4j
@RestController
@RequestMapping("/api/approvals")
@RequiredArgsConstructor
@Tag(name = "Approvals", description = "Human-in-the-loop approval management")
public class ApprovalController {

    private final ApprovalWorkflow approvalWorkflow;
    private final RbacService rbacService;
    private final AuditLogger auditLogger;

    @GetMapping
    @Operation(summary = "List approval tasks", description = "List all or only pending approval tasks")
    public ResponseEntity<List<ApprovalTaskEntity>> list(
            @Parameter(description = "Filter by pending status only")
            @RequestParam(defaultValue = "true") boolean pendingOnly) {
        List<ApprovalTaskEntity> tasks = pendingOnly
                ? approvalWorkflow.listPending()
                : approvalWorkflow.listAll();
        return ResponseEntity.ok(tasks);
    }

    @GetMapping("/{approvalId}")
    @Operation(summary = "Get a specific approval task by ID")
    public ResponseEntity<?> getById(@PathVariable String approvalId) {
        return approvalWorkflow.findById(approvalId)
                .<ResponseEntity<?>>map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @PostMapping("/{approvalId}/approve")
    @Operation(summary = "Approve a high-risk action")
    public ResponseEntity<Map<String, String>> approve(
            @PathVariable String approvalId,
            HttpServletRequest httpRequest) {
        String approver = rbacService.currentUserId();
        approvalWorkflow.decide(approvalId, true, approver, null);

        auditLogger.log(AuditEvent.builder()
                .actor(approver).action("APPROVAL_DECIDED")
                .resourceType("approval_task").resourceId(approvalId)
                .params(Map.of("decision", "APPROVED"))
                .ipAddress(httpRequest.getRemoteAddr())
                .build());

        return ResponseEntity.ok(Map.of("approvalId", approvalId, "status", "APPROVED"));
    }

    @PostMapping("/{approvalId}/reject")
    @Operation(summary = "Reject a high-risk action")
    public ResponseEntity<Map<String, String>> reject(
            @PathVariable String approvalId,
            @RequestBody(required = false) Map<String, String> body,
            HttpServletRequest httpRequest) {
        String approver = rbacService.currentUserId();
        String reason = body != null ? body.getOrDefault("reason", "No reason provided") : "No reason provided";
        approvalWorkflow.decide(approvalId, false, approver, reason);

        auditLogger.log(AuditEvent.builder()
                .actor(approver).action("APPROVAL_DECIDED")
                .resourceType("approval_task").resourceId(approvalId)
                .params(Map.of("decision", "REJECTED", "reason", reason))
                .ipAddress(httpRequest.getRemoteAddr())
                .build());

        return ResponseEntity.ok(Map.of("approvalId", approvalId, "status", "REJECTED"));
    }
}

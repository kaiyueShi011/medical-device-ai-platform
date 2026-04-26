package com.medops.api.controller;

import com.medops.agent.AgentOrchestrator;
import com.medops.audit.AuditEvent;
import com.medops.audit.AuditLogger;
import com.medops.audit.otel.AgentTracer;
import com.medops.common.dto.AgentRequest;
import com.medops.common.dto.AgentResponse;
import com.medops.security.rbac.RbacService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * AgentController —— AI Agent 诊断功能的 REST 入口。
 *
 * <p>职责边界清晰：鉴权（RBAC）→ 分布式链路追踪（AgentTracer）→ 执行（Orchestrator）→ 审计日志。
 * 不包含任何业务逻辑，只做请求路由和横切关注点的编排。
 * userId 从安全上下文中获取而非由客户端传入，防止调用方伪造操作者身份。
 */
@Slf4j
@RestController
@RequestMapping("/api/agent")
@RequiredArgsConstructor
@Tag(name = "Agent", description = "AI Agent diagnosis APIs")
public class AgentController {

    private final AgentOrchestrator orchestrator;
    private final AuditLogger auditLogger;
    private final AgentTracer agentTracer;
    private final RbacService rbacService;

    /**
     * 提交 AI Agent 诊断请求，同步等待执行结果。
     *
     * <p>流程：用认证上下文中的 userId 覆盖请求体中的用户字段（防篡改），
     * 将整个 Orchestrator 调用包裹在 OTel Span 内以支持全链路追踪，
     * 最终无论成败都写入一条审计记录（审计在 Span 之外执行，不影响链路得分）。
     */
    @PostMapping("/diagnose")
    @Operation(summary = "Submit a diagnosis request to the AI Agent")
    public ResponseEntity<AgentResponse> diagnose(
            @Valid @RequestBody AgentRequest request,
            HttpServletRequest httpRequest) {

        // 强制使用服务端认证上下文中的用户 ID，忽略请求体中可能存在的 userId 字段
        String userId = rbacService.currentUserId();
        request = AgentRequest.builder()
                .sessionId(request.getSessionId())
                .deviceId(request.getDeviceId())
                .alertId(request.getAlertId())
                .userMessage(request.getUserMessage())
                .userId(userId)
                .build();

        final AgentRequest finalRequest = request;
        long startMs = System.currentTimeMillis();
        // 在 OTel Span 内执行，确保 Agent 内部所有子操作都能关联到同一条链路
        AgentResponse response = agentTracer.trace(
                "agent.diagnose", request.getSessionId(), null,
                () -> orchestrator.run(finalRequest));

        long durationMs = System.currentTimeMillis() - startMs;
        // 审计日志异步写入，不阻塞响应返回；记录操作结果（包括耗时）便于后续合规审查
        auditLogger.log(AuditEvent.builder()
                .actor(userId)
                .action("AGENT_DIAGNOSE")
                .sessionId(response.getSessionId())
                .traceId(response.getTraceId())
                .params(Map.of("deviceId", String.valueOf(finalRequest.getDeviceId()),
                               "alertId", String.valueOf(finalRequest.getAlertId()),
                               "message", finalRequest.getUserMessage()))
                .result(Map.of("finalState", String.valueOf(response.getFinalState()),
                               "durationMs", durationMs))
                .ipAddress(httpRequest.getRemoteAddr())
                .build());

        return ResponseEntity.ok(response);
    }
}

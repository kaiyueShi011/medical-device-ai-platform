package com.medops.api.controller;

import com.medops.audit.AuditLogger;
import com.medops.common.dto.PageResult;
import com.medops.persistence.entity.AgentPlanStepEntity;
import com.medops.persistence.entity.AgentSessionEntity;
import com.medops.persistence.entity.AuditLogEntity;
import com.medops.persistence.repository.AgentPlanStepRepository;
import com.medops.persistence.repository.AgentSessionRepository;
import com.medops.persistence.repository.AuditLogRepository;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * Agent 会话查询控制器，提供只读的会话状态和执行链路查询接口。
 * 注意：本控制器仅用于查询和追溯，不负责 Agent 的创建和执行——
 * Agent 的启动通过其他服务发起，执行过程通过 WebSocket 实时推送。
 */
@RestController
@RequestMapping("/api/agent/sessions")
@RequiredArgsConstructor
@Tag(name = "Agent Sessions", description = "Query agent session state and trace")
public class AgentSessionController {

    private final AgentSessionRepository sessionRepository;
    private final AgentPlanStepRepository planStepRepository;
    private final AuditLogRepository auditLogRepository;

    @GetMapping("/{sessionId}")
    @Operation(summary = "Get agent session details")
    public ResponseEntity<AgentSessionEntity> getSession(@PathVariable String sessionId) {
        return sessionRepository.findById(sessionId)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @GetMapping("/{sessionId}/steps")
    @Operation(summary = "Get execution plan steps for a session")
    public ResponseEntity<List<AgentPlanStepEntity>> getSteps(@PathVariable String sessionId) {
        return ResponseEntity.ok(planStepRepository.findBySessionIdOrderByStepNo(sessionId));
    }

    /**
     * 获取会话的完整执行链路，将会话基本信息、计划步骤和操作日志聚合返回。
     * 用于运维排查和合规审计，提供单次 HTTP 请求获取全链路视图的能力，
     * 避免前端多次请求带来的数据不一致问题。
     * session 不存在时返回空 Map 而非 404，保证 steps 和 auditLogs 仍可访问
     */
    @GetMapping("/{sessionId}/trace")
    @Operation(summary = "Get full audit trace for a session")
    public ResponseEntity<Map<String, Object>> getTrace(@PathVariable String sessionId) {
        AgentSessionEntity session = sessionRepository.findById(sessionId)
                .orElse(null);
        List<AgentPlanStepEntity> steps = planStepRepository.findBySessionIdOrderByStepNo(sessionId);
        List<AuditLogEntity> auditLogs = auditLogRepository.findBySessionIdOrderByCreatedAtAsc(sessionId);
        return ResponseEntity.ok(Map.of(
                "session", session != null ? session : Map.of(),
                "steps", steps,
                "auditLogs", auditLogs
        ));
    }
}

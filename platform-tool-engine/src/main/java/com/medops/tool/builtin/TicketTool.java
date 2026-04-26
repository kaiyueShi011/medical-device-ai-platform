package com.medops.tool.builtin;

import com.medops.common.dto.ToolResult;
import com.medops.common.enums.RiskLevel;
import com.medops.common.util.IdGenerator;
import com.medops.persistence.entity.TicketEntity;
import com.medops.persistence.repository.TicketRepository;
import com.medops.security.rbac.RbacService;
import com.medops.tool.annotation.AgentTool;
import com.medops.tool.annotation.ToolParam;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Map;

/**
 * 工单管理工具 —— 提供工单创建和更新功能。
 *
 * <p>工单是诊断结果的持久化记录，Agent 在完成诊断后通常会：
 * <ol>
 *   <li>调用 create_ticket 创建工单（记录故障信息）</li>
 *   <li>诊断完成后调用 update_ticket 更新状态和解决方案</li>
 * </ol>
 *
 * <p>create_ticket 为低风险写操作（idempotent=false），有5分钟幂等窗口防重复创建。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class TicketTool {

    private final TicketRepository ticketRepository; // 工单持久化
    private final RbacService rbacService;           // 获取当前操作用户 ID
    private final IdGenerator idGenerator;           // 生成工单 ID（tkt-xxxxxxxx 格式）

    /**
     * 创建运维工单 —— 将故障信息持久化为工单，便于后续跟踪和审计。
     * idempotent=false：防止 Agent 在5分钟内重复创建相同工单。
     */
    @AgentTool(
        name = "create_ticket",
        description = "为设备故障创建运维工单",
        riskLevel = RiskLevel.LOW,
        idempotent = false // 非幂等：创建工单应唯一，防重复
    )
    public ToolResult createTicket(
            @ToolParam(name = "device_id", description = "设备ID", required = true) String deviceId,
            @ToolParam(name = "alert_id", description = "关联告警ID", required = false) String alertId,
            @ToolParam(name = "title", description = "工单标题", required = true) String title,
            @ToolParam(name = "description", description = "故障描述", required = false) String description,
            @ToolParam(name = "priority", description = "优先级: LOW/MEDIUM/HIGH/CRITICAL", required = false) String priority) {

        TicketEntity ticket = new TicketEntity();
        ticket.setId(idGenerator.generateId("tkt")); // 生成 tkt-xxxxxxxxxxxx 格式 ID
        ticket.setDeviceId(deviceId);
        ticket.setAlertId(alertId);
        ticket.setTitle(title);
        ticket.setDescription(description);
        ticket.setPriority(priority != null ? priority : "MEDIUM"); // 未指定优先级默认中等
        ticket.setStatus("OPEN");
        ticket.setCreatedBy(rbacService.currentUserId()); // 记录创建人（审计用）
        ticket.setCreatedAt(Instant.now());
        ticket.setUpdatedAt(Instant.now());

        ticketRepository.save(ticket);
        log.info("Created ticket {} for device {}", ticket.getId(), deviceId);
        return ToolResult.ok("create_ticket", Map.of("ticketId", ticket.getId(), "status", "OPEN"));
    }

    /**
     * 更新工单状态或解决方案。
     * idempotent=true：多次更新为相同状态是安全的（幂等写操作）。
     */
    @AgentTool(
        name = "update_ticket",
        description = "更新工单状态或描述",
        riskLevel = RiskLevel.LOW,
        idempotent = true
    )
    public ToolResult updateTicket(
            @ToolParam(name = "ticket_id", description = "工单ID", required = true) String ticketId,
            @ToolParam(name = "status", description = "新状态: OPEN/IN_PROGRESS/RESOLVED/CLOSED", required = false) String status,
            @ToolParam(name = "resolution", description = "解决方案描述", required = false) String resolution) {

        return ticketRepository.findById(ticketId).map(ticket -> {
            if (status != null) ticket.setStatus(status);
            if (resolution != null) ticket.setResolution(resolution);
            ticket.setUpdatedAt(Instant.now());
            // 工单关闭/解决时记录关闭时间（用于统计 MTTR）
            if ("CLOSED".equals(status) || "RESOLVED".equals(status)) {
                ticket.setClosedAt(Instant.now());
            }
            ticketRepository.save(ticket);
            return ToolResult.ok("update_ticket", Map.of("ticketId", ticketId, "status", ticket.getStatus()));
        }).orElse(ToolResult.fail("update_ticket", "Ticket not found: " + ticketId));
    }
}

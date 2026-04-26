package com.medops.common.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Builder;
import lombok.Data;

/**
 * Agent 诊断请求 DTO —— 前端提交的诊断任务入参。
 *
 * <p>userMessage 为必填项（@NotBlank），其余字段辅助提供设备和告警上下文。
 * sessionId 为空时由 AgentOrchestrator 自动生成（支持新建会话）。
 */
@Data
@Builder
public class AgentRequest {
    @NotBlank
    private String sessionId;   // 会话 ID（为空时自动生成，非空时续接已有会话）
    private String deviceId;    // 目标设备 ID（用于工具调用参数和历史案例过滤）
    private String alertId;     // 关联告警 ID（可选，用于加载告警上下文）
    @NotBlank
    private String userMessage; // 用户输入的故障描述（必填，驱动整个诊断流程）
    private String userId;      // 请求用户 ID（由 AgentController 从 JWT 中提取，前端无需传入）
}

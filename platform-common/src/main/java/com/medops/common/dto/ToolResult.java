package com.medops.common.dto;

import lombok.Builder;
import lombok.Data;
import java.time.Instant;
import java.util.Map;

/**
 * 工具执行结果 DTO —— 统一封装所有工具调用的返回值。
 *
 * <p>通过 success 字段区分成功和失败，AgentOrchestrator/SupervisorAgent
 * 根据 errorCode 识别特殊状态（如 APPROVAL_REQUIRED）。
 *
 * <p>静态工厂方法提供常见场景的简洁创建方式：
 * <ul>
 *   <li>{@link #ok}：工具执行成功，封装数据</li>
 *   <li>{@link #fail}：工具执行失败，封装错误消息</li>
 *   <li>{@link #rejected}：工具被拒绝执行（权限/安全拦截）</li>
 * </ul>
 */
@Data
@Builder
public class ToolResult {
    private boolean success;      // 执行是否成功
    private String toolName;      // 工具名称
    private Object data;          // 工具返回数据（成功时有效）
    private String errorMessage;  // 错误描述（失败时有效）
    private String errorCode;     // 错误码（APPROVAL_REQUIRED/TIMEOUT/DUPLICATE 等特殊状态）
    private Instant executedAt;   // 执行时间戳（用于审计）
    private long durationMs;      // 执行耗时（由 ToolExecutor 写入）
    private Map<String, Object> metadata; // 扩展元数据（如审批 ID 等）

    /** 工具执行成功：封装返回数据 */
    public static ToolResult ok(String toolName, Object data) {
        return ToolResult.builder()
                .success(true)
                .toolName(toolName)
                .data(data)
                .executedAt(Instant.now())
                .build();
    }

    /** 工具执行失败：封装错误消息 */
    public static ToolResult fail(String toolName, String errorMessage) {
        return ToolResult.builder()
                .success(false)
                .toolName(toolName)
                .errorMessage(errorMessage)
                .executedAt(Instant.now())
                .build();
    }

    /** 工具被拒绝：权限不足或安全策略拦截 */
    public static ToolResult rejected(String reason) {
        return ToolResult.builder()
                .success(false)
                .errorCode("REJECTED")
                .errorMessage(reason)
                .executedAt(Instant.now())
                .build();
    }
}

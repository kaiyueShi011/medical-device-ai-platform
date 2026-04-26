package com.medops.common.exception;

/**
 * 工具执行异常 —— 工具调用过程中的结构化错误。
 *
 * <p>携带 toolName 和 errorCode 便于日志追踪和前端错误展示。
 * 常见错误码：NOT_FOUND（工具未注册）、TIMEOUT（执行超时）、
 * PERMISSION_DENIED（权限不足）、CIRCUIT_OPEN（熔断器断开）。
 */
public class ToolExecutionException extends RuntimeException {
    private final String toolName;  // 发生错误的工具名称
    private final String errorCode; // 标准化错误码（供前端/监控系统识别）

    public ToolExecutionException(String toolName, String errorCode, String message) {
        super(message);
        this.toolName = toolName;
        this.errorCode = errorCode;
    }

    public ToolExecutionException(String toolName, String errorCode, String message, Throwable cause) {
        super(message, cause);
        this.toolName = toolName;
        this.errorCode = errorCode;
    }

    public String getToolName() { return toolName; }
    public String getErrorCode() { return errorCode; }
}

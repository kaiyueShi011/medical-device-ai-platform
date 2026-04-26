package com.medops.common.exception;

/**
 * Agent 业务异常 —— 诊断流程中可预期的业务错误。
 *
 * <p>携带 code 字段用于区分不同错误类型（如 ROUTE_FAILED/PLAN_FAILED），
 * GlobalExceptionHandler 捕获后映射为标准的 HTTP 500 响应，避免暴露内部堆栈。
 */
public class AgentException extends RuntimeException {
    private final String code; // 业务错误码（用于前端区分错误类型）

    public AgentException(String code, String message) {
        super(message);
        this.code = code;
    }

    public AgentException(String code, String message, Throwable cause) {
        super(message, cause);
        this.code = code;
    }

    public String getCode() { return code; }
}

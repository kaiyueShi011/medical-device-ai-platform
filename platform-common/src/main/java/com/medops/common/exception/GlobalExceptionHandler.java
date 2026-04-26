package com.medops.common.exception;

import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.Instant;
import java.util.Map;

/**
 * 全局异常处理器 —— 将所有未捕获异常转换为标准化的 HTTP 错误响应。
 *
 * <p>遵循安全原则：对外只返回安全的错误摘要，不暴露内部堆栈和系统信息。
 * 详细错误信息通过日志记录，便于排查问题。
 *
 * <p>响应格式统一包含：code（错误码）、message（错误描述）、timestamp（时间戳）。
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    /** Agent 业务异常：500，包含业务错误码和消息 */
    @ExceptionHandler(AgentException.class)
    public ResponseEntity<Map<String, Object>> handleAgentException(AgentException ex) {
        log.error("Agent error [{}]: {}", ex.getCode(), ex.getMessage());
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of(
                "code", ex.getCode(),
                "message", ex.getMessage(),
                "timestamp", Instant.now().toString()
        ));
    }

    /** 工具执行异常：400，包含工具名和错误码（非 500，因为通常是参数/配置问题） */
    @ExceptionHandler(ToolExecutionException.class)
    public ResponseEntity<Map<String, Object>> handleToolException(ToolExecutionException ex) {
        log.error("Tool execution error [{}] tool={}: {}", ex.getErrorCode(), ex.getToolName(), ex.getMessage());
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of(
                "code", ex.getErrorCode(),
                "tool", ex.getToolName(),
                "message", ex.getMessage(),
                "timestamp", Instant.now().toString()
        ));
    }

    /** 兜底异常处理：500，返回通用错误消息，不暴露内部细节（安全原则） */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, Object>> handleGeneral(Exception ex) {
        log.error("Unexpected error", ex); // 堆栈信息只记录日志，不返回给客户端
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of(
                "code", "INTERNAL_ERROR",
                "message", "An unexpected error occurred", // 不返回 ex.getMessage()，防止信息泄露
                "timestamp", Instant.now().toString()
        ));
    }
}

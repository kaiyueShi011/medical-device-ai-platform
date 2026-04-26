package com.medops.tool.executor;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.medops.audit.metrics.AgentMetrics;
import com.medops.common.dto.ToolResult;
import com.medops.common.enums.RiskLevel;
import com.medops.common.exception.ToolExecutionException;
import com.medops.security.rbac.Permission;
import com.medops.security.rbac.RbacService;
import com.medops.tool.approval.ApprovalWorkflow;
import com.medops.tool.registry.ToolDefinitionEntry;
import com.medops.tool.registry.ToolRegistry;
import com.medops.tool.ratelimit.ToolRateLimiter;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.*;

/**
 * 工具执行引擎 —— 安全执行 Agent 工具调用的核心组件。
 *
 * <p>执行前依次通过七道防线：
 * <ol>
 *   <li>工具存在性检查：工具是否已在注册表中注册</li>
 *   <li>参数校验：必填参数、类型、范围是否合法</li>
 *   <li>权限检查：当前用户是否有权执行高风险工具</li>
 *   <li>限流检查：是否超过用户级别的调用频率限制</li>
 *   <li>幂等性检查：5 分钟内是否已执行相同操作（防重复）</li>
 *   <li>审批门控：高风险工具须人工审批后才执行</li>
 *   <li>熔断器 + 超时：防止单个工具故障拖垮整个系统</li>
 * </ol>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ToolExecutor {

    private final ToolRegistry toolRegistry;             // 工具注册表（工具名 → 实现类方法）
    private final ParameterValidator parameterValidator; // 基于 JSON Schema 的参数校验
    private final IdempotencyChecker idempotencyChecker; // Redis 实现的幂等性检查
    private final RbacService rbacService;               // 基于角色的权限控制
    private final ApprovalWorkflow approvalWorkflow;     // 人工审批流程
    private final ToolRateLimiter rateLimiter;           // 令牌桶限流（Bucket4j）
    private final CircuitBreakerRegistry circuitBreakerRegistry; // Resilience4j 熔断器注册表
    private final ObjectMapper objectMapper;             // JSON 序列化/反序列化
    private final AgentMetrics agentMetrics;             // Prometheus 指标埋点

    // 使用 Java 21 虚拟线程池，支持高并发工具调用（每个任务独占一个轻量虚拟线程）
    private final ExecutorService executorService = Executors.newVirtualThreadPerTaskExecutor();

    /**
     * 执行工具调用，经过七道防线后通过反射调用工具实现方法。
     *
     * @param toolName  工具名称（与 @AgentTool 注解中的 name 对应）
     * @param params    工具参数（键值对，LLM 生成的 JSON 解析结果）
     * @param sessionId 当前会话 ID（用于幂等性检查和审批关联）
     * @param traceId   全链路追踪 ID（用于日志关联）
     * @return ToolResult 包含执行结果、耗时、错误码等信息
     */
    public ToolResult execute(String toolName, Map<String, Object> params,
                              String sessionId, String traceId) {
        long startMs = System.currentTimeMillis();
        String userId = rbacService.currentUserId(); // 从 Spring Security 上下文获取当前用户

        // ── 防线 1：工具存在性检查 ────────────────────────────────────────
        ToolDefinitionEntry tool = toolRegistry.getTool(toolName)
                .orElseThrow(() -> new ToolExecutionException(toolName, "NOT_FOUND",
                        "Tool '" + toolName + "' not registered"));

        // ── 防线 2：参数校验（基于工具注解定义的 JSON Schema）────────────────
        parameterValidator.validate(tool, params);

        // ── 防线 3：高风险工具权限检查 ────────────────────────────────────
        // 高风险操作（如重启设备、修改配置）要求用户具有 TOOL_EXEC_HIGH_RISK 权限
        if (tool.getRiskLevel().requiresApproval()) {
            if (!rbacService.hasPermission(Permission.TOOL_EXEC_HIGH_RISK)) {
                return ToolResult.builder()
                        .success(false)
                        .toolName(toolName)
                        .errorCode("PERMISSION_DENIED")
                        .errorMessage("User lacks permission for high-risk tool: " + toolName)
                        .executedAt(Instant.now())
                        .build();
            }
        }

        // ── 防线 4：限流检查（令牌桶算法，防止 LLM 无限循环调用工具）────────
        if (!rateLimiter.tryAcquire(userId, toolName)) {
            return ToolResult.fail(toolName, "Rate limit exceeded for tool: " + toolName);
        }

        // ── 防线 5：幂等性检查（仅对非幂等工具，防止 5 分钟内重复执行）────────
        // 查询类工具天然幂等（多次执行结果相同），写操作类工具需要防重
        if (!tool.isIdempotent() && idempotencyChecker.isDuplicate(userId, toolName, params)) {
            return ToolResult.builder()
                    .success(false)
                    .toolName(toolName)
                    .errorCode("DUPLICATE")
                    .errorMessage("Duplicate execution detected within 5-minute window")
                    .executedAt(Instant.now())
                    .build();
        }

        // ── 防线 6：审批门控（高风险工具在此暂停，等待人工审批）────────────
        // 审批通过后由 ApprovalGrantedEvent 驱动恢复执行
        if (tool.isRequiresApproval()) {
            agentMetrics.recordApprovalRequested(toolName);
            return approvalWorkflow.requestApproval(toolName, params, sessionId, tool.getRiskLevel());
        }

        // ── 防线 7：熔断器保护 + 超时控制 ────────────────────────────────
        // 每个工具独立一个熔断器，失败率超阈值时自动熔断，防止故障扩散
        logToolInvocation(toolName, params);
        CircuitBreaker cb = circuitBreakerRegistry.circuitBreaker(toolName);
        try {
            // cb.executeCallable 在熔断器保护下执行，超时时抛 TimeoutException
            ToolResult result = cb.executeCallable(() -> invokeWithTimeout(tool, params));
            long durationMs = System.currentTimeMillis() - startMs;
            result.setDurationMs(durationMs);
            logToolResult(toolName, durationMs, result.isSuccess(), result.getData());
            agentMetrics.recordToolCall(toolName, result.isSuccess(), durationMs);
            return result;
        } catch (Exception e) {
            long durationMs = System.currentTimeMillis() - startMs;
            logToolResult(toolName, durationMs, false, e.getMessage());
            agentMetrics.recordToolCall(toolName, false, durationMs);
            return ToolResult.fail(toolName, e.getMessage());
        }
    }

    /**
     * 在虚拟线程中执行工具，并应用超时限制。
     * 超时后取消 Future（发送中断信号），防止工具线程泄漏。
     */
    private ToolResult invokeWithTimeout(ToolDefinitionEntry tool, Map<String, Object> params)
            throws Exception {
        Future<ToolResult> future = executorService.submit(() -> invokeTool(tool, params));
        try {
            // 等待工具执行完成，超过配置的超时时间则抛出 TimeoutException
            return future.get(tool.getTimeoutSeconds(), TimeUnit.SECONDS);
        } catch (TimeoutException e) {
            future.cancel(true); // 发送中断信号给工具线程
            throw new ToolExecutionException(tool.getName(), "TIMEOUT",
                    "Tool execution timed out after " + tool.getTimeoutSeconds() + "s");
        }
    }

    /**
     * 通过 Java 反射调用工具实现方法，将 Map 参数按 @ToolParam 注解映射到方法参数。
     * LLM 生成的参数类型可能不匹配（如 Integer vs Long），ObjectMapper 负责类型转换。
     */
    private ToolResult invokeTool(ToolDefinitionEntry tool, Map<String, Object> params) {
        try {
            Method method = tool.getMethod();
            Parameter[] methodParams = method.getParameters();
            Object[] args = new Object[methodParams.length];
            for (int i = 0; i < methodParams.length; i++) {
                // 读取 @ToolParam 注解获取参数名，从 Map 中取值并转换类型
                var tp = methodParams[i].getAnnotation(com.medops.tool.annotation.ToolParam.class);
                if (tp != null && params != null && params.containsKey(tp.name())) {
                    args[i] = convertParam(params.get(tp.name()), methodParams[i].getType());
                }
            }
            // 反射调用工具实现方法
            Object result = method.invoke(tool.getBean(), args);
            // 若工具方法直接返回 ToolResult，透传；否则包装为成功结果
            if (result instanceof ToolResult tr) return tr;
            return ToolResult.ok(tool.getName(), result);
        } catch (Exception e) {
            // 反射调用失败时，取 cause（避免 InvocationTargetException 包装层）
            Throwable cause = e.getCause() != null ? e.getCause() : e;
            return ToolResult.fail(tool.getName(), cause.getMessage());
        }
    }

    /**
     * 参数类型转换：将 Map 中的值转换为目标方法参数类型。
     * LLM 生成 JSON 时数字均为 Double，需转换为 Integer/Long 等具体类型。
     */
    private Object convertParam(Object value, Class<?> targetType) {
        if (value == null) return null;
        if (targetType.isInstance(value)) return value; // 类型已匹配，直接返回
        return objectMapper.convertValue(value, targetType); // 通过 Jackson 转换
    }

    /** 格式化打印工具调用入参（仅 INFO 级别启用时才序列化，避免性能损耗） */
    private void logToolInvocation(String toolName, Map<String, Object> params) {
        if (!log.isInfoEnabled()) return;
        String paramsStr;
        try {
            paramsStr = objectMapper.writeValueAsString(params);
        } catch (Exception e) {
            paramsStr = String.valueOf(params);
        }
        log.info("""
                ╔══════════════════════════════════
                ║ TOOL CALL: {}
                ║ INPUT: {}
                ╚══════════════════════════════════""", toolName, paramsStr);
    }

    /** 格式化打印工具执行结果（超过 500 字符时截断，防止日志过大） */
    private void logToolResult(String toolName, long durationMs, boolean success, Object result) {
        if (!log.isInfoEnabled()) return;
        String resultStr;
        try {
            resultStr = objectMapper.writeValueAsString(result);
        } catch (Exception e) {
            resultStr = String.valueOf(result);
        }
        // 截断过长的输出，防止单条日志体积过大影响日志收集系统
        if (resultStr != null && resultStr.length() > 500) {
            resultStr = resultStr.substring(0, 500) + "...(truncated)";
        }
        log.info("""
                ╔══════════════════════════════════
                ║ TOOL RESULT: {} | {}ms | success={}
                ║ OUTPUT: {}
                ╚══════════════════════════════════""", toolName, durationMs, success, resultStr);
    }
}

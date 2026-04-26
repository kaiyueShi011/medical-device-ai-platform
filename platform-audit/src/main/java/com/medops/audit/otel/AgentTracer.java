package com.medops.audit.otel;

import io.micrometer.tracing.Span;
import io.micrometer.tracing.Tracer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.function.Supplier;

/**
 * AgentTracer —— 将 Agent 操作包装为 OpenTelemetry Span 的门面工具。
 *
 * <p>封装 Micrometer Tracing API，让业务层无需直接操作低层 Span 生命周期。
 * 通过 try-with-resources 管理 SpanInScope，确保 Span 在操作结束后必然 end()，
 * 即使发生异常也不会产生悬挂的 Span 导致链路图中出现孤立节点。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AgentTracer {

    private final Tracer tracer;

    /**
     * 在新 Span 的作用域内执行给定操作，并关联 Agent 会话上下文。
     *
     * <p>异常时打标 status=error 并重新抛出，确保链路图中可见失败状态，
     * 同时不吞掉原始异常，让上层决定如何处理。
     *
     * @param spanName  Span 名称，建议使用 "模块.操作" 格式，如 "agent.diagnose"
     * @param sessionId Agent 会话 ID，用于在分布式链路中关联同一会话的多个 Span
     * @param traceId   外部传入的 trace ID（可为 null，此时由框架自动生成）
     * @param operation 被追踪的业务逻辑，以 Supplier 方式延迟执行
     */
    public <T> T trace(String spanName, String sessionId, String traceId, Supplier<T> operation) {
        Span span = tracer.nextSpan()
                .name(spanName)
                .tag("session.id", sessionId != null ? sessionId : "")
                .tag("trace.id", traceId != null ? traceId : "");
        try (Tracer.SpanInScope ignored = tracer.withSpan(span.start())) {
            T result = operation.get();
            span.tag("status", "ok");
            return result;
        } catch (Exception e) {
            span.tag("status", "error");
            span.tag("error.message", e.getMessage());
            throw e;
        } finally {
            // finally 块保证 Span 在任何情况下都会结束，避免链路泄漏
            span.end();
        }
    }

    /**
     * 向当前线程绑定的活跃 Span 附加自定义标签。
     * 若当前无活跃 Span（如在非追踪上下文中调用），则静默忽略，不抛异常。
     */
    public void tagCurrentSpan(String key, String value) {
        Span current = tracer.currentSpan();
        if (current != null) {
            current.tag(key, value);
        }
    }
}

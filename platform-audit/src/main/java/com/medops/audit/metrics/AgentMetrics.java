package com.medops.audit.metrics;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * AgentMetrics —— Agent 运行时的 Micrometer 指标门面。
 *
 * <p>将 Agent 关键行为（任务执行、工具调用、LLM 调用、人工审批、护栏拦截）
 * 统一暴露为 Prometheus 指标，支持 Grafana 看板的实时监控与 SLA 告警。
 * 每次调用都动态 register + increment，Micrometer 内部会缓存已注册的 Meter，
 * 所以不需要在字段层面预先声明——代价是首次调用有轻微的哈希表查找开销。
 */
@Component
@RequiredArgsConstructor
public class AgentMetrics {

    private final MeterRegistry meterRegistry;

    /**
     * 记录一次 Agent 任务完成（无论成功还是失败）。
     * finalState 作为 tag 区分 COMPLETED/FAILED/INTERRUPTED，便于分别统计成功率。
     */
    public void recordAgentRun(String finalState, long durationMs) {
        Counter.builder("agent.task.total")
                .tag("state", finalState)
                .register(meterRegistry)
                .increment();
        Timer.builder("agent.task.duration")
                .tag("state", finalState)
                .register(meterRegistry)
                .record(Duration.ofMillis(durationMs));
    }

    /**
     * 记录一次工具调用，同时统计次数和耗时。
     * success=false 的情况需要重点关注，可能是工具幂等性或权限问题。
     */
    public void recordToolCall(String toolName, boolean success, long durationMs) {
        Counter.builder("agent.tool.calls")
                .tag("tool", toolName)
                .tag("success", String.valueOf(success))
                .register(meterRegistry)
                .increment();
        Timer.builder("agent.tool.duration")
                .tag("tool", toolName)
                .register(meterRegistry)
                .record(Duration.ofMillis(durationMs));
    }

    /**
     * 记录一次 LLM API 调用，按 provider（如 openai/azure/local）分组，
     * 便于在多模型路由策略下对比各 provider 的延迟和成功率。
     */
    public void recordLlmCall(String provider, boolean success, long durationMs) {
        Counter.builder("agent.llm.calls")
                .tag("provider", provider)
                .tag("success", String.valueOf(success))
                .register(meterRegistry)
                .increment();
        Timer.builder("agent.llm.duration")
                .tag("provider", provider)
                .register(meterRegistry)
                .record(Duration.ofMillis(durationMs));
    }

    /**
     * 记录一次人工审批请求触发。
     * 该指标趋势上升可能意味着 Agent 频繁遭遇高风险操作，需审查护栏阈值配置。
     */
    public void recordApprovalRequested(String toolName) {
        Counter.builder("agent.approval.requested")
                .tag("tool", toolName)
                .register(meterRegistry)
                .increment();
    }

    /**
     * 记录一次护栏拦截，violationType 说明违规类型（如 PII_LEAK、UNSAFE_COMMAND）。
     * 持续累积则需要排查输入来源或调整护栏规则。
     */
    public void recordGuardrailBlock(String violationType) {
        Counter.builder("agent.guardrail.blocked")
                .tag("violation", violationType)
                .register(meterRegistry)
                .increment();
    }
}

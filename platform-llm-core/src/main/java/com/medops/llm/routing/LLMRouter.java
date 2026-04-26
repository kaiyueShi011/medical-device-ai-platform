package com.medops.llm.routing;

import com.medops.audit.metrics.AgentMetrics;
import com.medops.llm.LLMProvider;
import com.medops.llm.model.ChatRequest;
import com.medops.llm.model.ChatResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * LLM 路由器 —— 统一入口，支持多 Provider 自动故障转移。
 *
 * <p>降级优先级：MiniMax（首选，成本低）→ Claude（中等）→ OpenAI（保底）
 * 任意 Provider 抛出异常时，自动切换到下一个，所有 Provider 均失败才向上抛出。
 */
@Slf4j
@Component
public class LLMRouter {

    // 按优先级排序：MiniMax（首选）→ Claude → OpenAI
    private static final List<String> PROVIDER_ORDER = List.of("minimax", "claude", "openai");

    private final List<LLMProvider> providers;   // Spring 注入的所有已启用 Provider
    private final AgentMetrics agentMetrics;     // 记录各 Provider 调用成功/失败指标

    public LLMRouter(List<LLMProvider> providers, AgentMetrics agentMetrics) {
        this.providers = providers;
        this.agentMetrics = agentMetrics;
    }

    /** 普通对话请求（不携带工具定义），按优先级尝试各 Provider */
    public ChatResponse chat(ChatRequest request) {
        return executeWithFallback(provider -> provider.chat(request));
    }

    /** 工具调用对话（Function Calling），按优先级尝试各 Provider */
    public ChatResponse chatWithTools(ChatRequest request) {
        return executeWithFallback(provider -> provider.chatWithTools(request));
    }

    /**
     * 文本向量化（Embedding），优先 MiniMax → OpenAI。
     * Claude 不支持 Embedding，因此不在候选列表中。
     */
    public float[] embed(String text) {
        for (String name : List.of("minimax", "openai")) {
            LLMProvider provider = findProvider(name);
            if (provider != null && provider.isHealthy()) {
                try {
                    return provider.embed(text);
                } catch (Exception e) {
                    log.warn("Embed failed on provider {}: {}", name, e.getMessage());
                    // 当前 Provider 失败，继续尝试下一个
                }
            }
        }
        throw new RuntimeException("All embedding providers failed or unavailable");
    }

    /**
     * 核心故障转移逻辑：按优先级依次尝试健康的 Provider。
     * 每次调用都记录耗时和成功/失败指标，用于 Prometheus 监控和告警。
     */
    private ChatResponse executeWithFallback(ProviderOperation operation) {
        Exception lastError = null;
        for (String name : PROVIDER_ORDER) {
            LLMProvider provider = findProvider(name);
            // 跳过未配置或已标记为不健康的 Provider（避免重复调用已知故障节点）
            if (provider == null || !provider.isHealthy()) continue;
            long startMs = System.currentTimeMillis();
            try {
                log.debug("Trying LLM provider: {}", name);
                ChatResponse response = operation.execute(provider);
                // 调用成功：记录成功指标，返回结果
                agentMetrics.recordLlmCall(name, true, System.currentTimeMillis() - startMs);
                log.debug("LLM provider {} succeeded", name);
                return response;
            } catch (Exception e) {
                // 调用失败：记录失败指标，尝试下一个 Provider
                agentMetrics.recordLlmCall(name, false, System.currentTimeMillis() - startMs);
                log.warn("LLM provider {} failed: {}. Trying next...", name, e.getMessage());
                lastError = e;
            }
        }
        // 所有 Provider 均失败时，抛出异常并携带最后一次错误信息
        throw new RuntimeException("All LLM providers failed. Last error: " +
                (lastError != null ? lastError.getMessage() : "unknown"), lastError);
    }

    /** 按名称查找已注册的 Provider（不区分大小写匹配由 getName() 保证） */
    private LLMProvider findProvider(String name) {
        return providers.stream()
                .filter(p -> p.getName().equals(name))
                .findFirst()
                .orElse(null);
    }

    /** 函数式接口：封装具体的 Provider 操作（chat 或 chatWithTools），便于复用故障转移逻辑 */
    @FunctionalInterface
    private interface ProviderOperation {
        ChatResponse execute(LLMProvider provider) throws Exception;
    }
}

package com.medops.llm;

import com.medops.llm.model.ChatRequest;
import com.medops.llm.model.ChatResponse;

/**
 * LLM Provider 接口 —— 定义大模型提供商的统一抽象。
 *
 * <p>所有具体实现（MiniMax、Claude、OpenAI）均实现此接口，
 * LLMRouter 通过此接口统一调用，实现故障转移时的无缝切换。
 *
 * <p>健康状态管理：Provider 在调用失败时将自身标记为 unhealthy，
 * LLMRouter 通过 isHealthy() 跳过已故障的 Provider，避免重复调用。
 */
public interface LLMProvider {
    /** 提供者名称（如 "minimax"、"claude"、"openai"），与 PROVIDER_ORDER 列表对应 */
    String getName();

    /** 检查当前提供者是否健康可用（上次调用成功=true，失败=false） */
    boolean isHealthy();

    /** 基础对话补全（无工具定义），适用于路由分类、反思、摘要等简单场景 */
    ChatResponse chat(ChatRequest request);

    /** 工具调用对话补全（Function Calling），附带工具定义让 LLM 决定调用哪个工具 */
    ChatResponse chatWithTools(ChatRequest request);

    /** 文本向量化：将文本转换为浮点向量，用于语义搜索。注意：Claude 不支持此方法 */
    float[] embed(String text);
}

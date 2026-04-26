package com.medops.llm.model;

import lombok.Builder;
import lombok.Data;
import lombok.Singular;

import java.util.List;

/**
 * LLM 对话请求 —— 统一封装对各 Provider 的对话调用参数。
 *
 * <p>设计：使用 @Singular 便于 Builder 模式逐条添加消息和工具定义，
 * systemPrompt 单独提取（不放入 messages）以保持与 messages 列表的清晰分离。
 */
@Data
@Builder
public class ChatRequest {
    @Singular
    private List<ChatMessage> messages;     // 对话历史消息列表（不含 system 消息）
    @Singular
    private List<ToolDefinition> tools;     // 工具定义列表（Function Calling 时传入）
    private String systemPrompt;            // 系统提示词（角色定义，独立于 messages 管理）
    private double temperature;             // 随机性（0.0=确定性最高，1.0=最随机）
    private int maxTokens;                  // 最大输出 token 数（控制响应长度和成本）
    private String model;                   // 可选：覆盖 Provider 默认模型（如临时使用特定模型）
}

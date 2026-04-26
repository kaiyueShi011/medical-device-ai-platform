package com.medops.llm.model;

import lombok.Builder;
import lombok.Data;
import java.util.List;

/**
 * LLM 对话响应 —— 统一封装各 Provider 的对话返回结果。
 *
 * <p>stopReason 的三种典型值：
 * <ul>
 *   <li>"end_turn"：LLM 自然结束回复（正常完成）</li>
 *   <li>"tool_use"：LLM 请求调用工具（Function Calling，需要 Agent 执行工具后继续）</li>
 *   <li>"max_tokens"：达到最大 token 限制（响应被截断，可能需要增加 maxTokens）</li>
 * </ul>
 */
@Data
@Builder
public class ChatResponse {
    private String content;           // LLM 生成的文本内容（工具调用时可能为空字符串）
    private List<ToolCall> toolCalls; // LLM 请求调用的工具列表（非空时表示 Function Calling）
    private String stopReason;        // 停止原因："end_turn"、"tool_use"、"max_tokens"
    private TokenUsage usage;         // Token 用量统计（成本监控和 Prometheus 指标）
    private String modelId;           // 实际使用的模型版本（记录实际调用的模型 ID）

    /** 判断响应是否包含工具调用请求（非空且非空列表） */
    public boolean hasToolCalls() {
        return toolCalls != null && !toolCalls.isEmpty();
    }

    /** Token 用量统计内部类，用于成本计算和 Prometheus 指标 */
    @Data
    @Builder
    public static class TokenUsage {
        private int inputTokens;   // 输入（提示词）消耗的 token 数
        private int outputTokens;  // 输出（生成内容）消耗的 token 数
    }
}

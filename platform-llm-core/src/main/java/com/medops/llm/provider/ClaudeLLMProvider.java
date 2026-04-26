package com.medops.llm.provider;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.medops.llm.LLMProvider;
import com.medops.llm.model.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.anthropic.AnthropicChatModel;
import org.springframework.ai.anthropic.AnthropicChatOptions;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Claude LLM Provider —— 通过 Spring AI Anthropic 接入 Claude 模型。
 *
 * <p>特点：
 * <ul>
 *   <li>使用 Spring AI 的 AnthropicChatModel，统一消息格式转换</li>
 *   <li>Function Calling 通过 ToolCallback 接口实现（internalToolExecutionEnabled=false
 *       表示不让 Spring AI 自动执行工具，由 ToolExecutor 统一处理）</li>
 *   <li>不支持 Embedding（Anthropic API 无 embedding 端点），调用时直接抛出不支持异常</li>
 * </ul>
 *
 * <p>仅当配置 {@code app.llm.claude.enabled=true} 时启用（默认 true，作为备用 Provider）。
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.llm.claude.enabled", havingValue = "true", matchIfMissing = true)
public class ClaudeLLMProvider implements LLMProvider {

    private final AnthropicChatModel anthropicChatModel; // Spring AI 封装的 Anthropic 客户端
    private final ObjectMapper objectMapper;             // JSON 序列化（工具参数解析）
    // AtomicBoolean 保证多线程并发访问健康状态的线程安全
    private final AtomicBoolean healthy = new AtomicBoolean(true);

    @Override
    public String getName() { return "claude"; }

    @Override
    public boolean isHealthy() { return healthy.get(); }

    /** 普通对话：将内部消息格式转换为 Spring AI Prompt，调用 AnthropicChatModel */
    @Override
    public ChatResponse chat(ChatRequest request) {
        try {
            List<Message> messages = convertMessages(request);
            var response = anthropicChatModel.call(new Prompt(messages));
            healthy.set(true); // 调用成功，标记健康
            return ChatResponse.builder()
                    .content(response.getResult().getOutput().getText())
                    .stopReason("end_turn")
                    .build();
        } catch (Exception e) {
            log.error("Claude chat error: {}", e.getMessage());
            healthy.set(false); // 标记不健康，LLMRouter 将切换到下一个 Provider
            throw new RuntimeException("Claude provider error: " + e.getMessage(), e);
        }
    }

    /**
     * 工具调用对话：构建 ToolCallback 列表，设置 internalToolExecutionEnabled=false，
     * 让 Claude 返回工具调用请求而不自动执行（由 ToolExecutor 统一处理）。
     */
    @Override
    public ChatResponse chatWithTools(ChatRequest request) {
        if (request.getTools() == null || request.getTools().isEmpty()) {
            return chat(request); // 无工具时降级为普通对话
        }
        try {
            // 将工具定义转换为 Spring AI ToolCallback（仅传递 Schema，不实现实际执行逻辑）
            List<ToolCallback> callbacks = request.getTools().stream()
                    .map(this::toToolCallback)
                    .toList();

            AnthropicChatOptions options = AnthropicChatOptions.builder()
                    .toolCallbacks(callbacks)
                    .internalToolExecutionEnabled(false) // 禁止 Spring AI 内部执行工具，由 ToolExecutor 接管
                    .build();

            List<Message> messages = convertMessages(request);
            var response = anthropicChatModel.call(new Prompt(messages, options));
            healthy.set(true);

            AssistantMessage output = response.getResult().getOutput();
            // 将 Spring AI 格式的工具调用转换为内部 ToolCall 格式
            List<com.medops.llm.model.ToolCall> toolCalls = parseToolCalls(output.getToolCalls());

            return ChatResponse.builder()
                    .content(output.getText())
                    .toolCalls(toolCalls)
                    .stopReason(toolCalls.isEmpty() ? "end_turn" : "tool_use")
                    .build();
        } catch (Exception e) {
            log.error("Claude chatWithTools error: {}", e.getMessage());
            healthy.set(false);
            throw new RuntimeException("Claude provider error: " + e.getMessage(), e);
        }
    }

    /** Claude 不支持 Embedding，直接抛出不支持操作异常（LLMRouter 会跳过 Claude 执行 embed） */
    @Override
    public float[] embed(String text) {
        throw new UnsupportedOperationException("Claude does not support embeddings; use MiniMax or OpenAI provider");
    }

    /**
     * 将内部工具定义转换为 Spring AI ToolCallback。
     * ToolCallback 的 call() 方法不实现任何逻辑（工具执行由 ToolExecutor 处理），
     * 仅用于将工具 Schema 传递给 Claude API。
     */
    private ToolCallback toToolCallback(com.medops.llm.model.ToolDefinition tool) {
        String inputSchema;
        try {
            // 将 JsonNode Schema 序列化为字符串，Spring AI 需要字符串格式
            inputSchema = tool.getParametersSchema() != null
                    ? objectMapper.writeValueAsString(tool.getParametersSchema())
                    : "{\"type\":\"object\",\"properties\":{}}";
        } catch (Exception e) {
            inputSchema = "{\"type\":\"object\",\"properties\":{}}";
        }
        ToolDefinition springDef = ToolDefinition.builder()
                .name(tool.getName())
                .description(tool.getDescription())
                .inputSchema(inputSchema)
                .build();
        return new ToolCallback() {
            @Override
            public ToolDefinition getToolDefinition() { return springDef; }
            @Override
            public String call(String arguments) { return ""; } // 空实现，ToolExecutor 负责实际执行
        };
    }

    /** 将 Spring AI 格式的工具调用列表转换为内部 ToolCall 格式，解析参数 JSON */
    private List<com.medops.llm.model.ToolCall> parseToolCalls(
            List<AssistantMessage.ToolCall> springToolCalls) {
        if (springToolCalls == null) return List.of();
        return springToolCalls.stream().map(tc -> {
            try {
                JsonNode args = objectMapper.readTree(tc.arguments()); // 将参数字符串解析为 JsonNode
                return com.medops.llm.model.ToolCall.builder()
                        .id(tc.id()).name(tc.name()).arguments(args).build();
            } catch (Exception e) {
                log.warn("Failed to parse tool call arguments for {}: {}", tc.name(), e.getMessage());
                return com.medops.llm.model.ToolCall.builder().id(tc.id()).name(tc.name()).build();
            }
        }).toList();
    }

    /** 将内部 ChatMessage 列表转换为 Spring AI 的 Message 列表 */
    private List<Message> convertMessages(ChatRequest request) {
        List<Message> messages = new ArrayList<>();
        // 系统提示词单独处理（独立于 messages 列表）
        if (request.getSystemPrompt() != null) {
            messages.add(new SystemMessage(request.getSystemPrompt()));
        }
        for (ChatMessage msg : request.getMessages()) {
            messages.add(switch (msg.getRole()) {
                case USER -> new UserMessage(msg.getContent());
                case ASSISTANT -> new AssistantMessage(msg.getContent());
                case SYSTEM -> new SystemMessage(msg.getContent());
                default -> new UserMessage(msg.getContent()); // TOOL 消息降级为 USER（Claude 的限制）
            });
        }
        return messages;
    }
}

package com.medops.llm.provider;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.medops.llm.LLMProvider;
import com.medops.llm.model.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.OpenAiEmbeddingModel;
import org.springframework.ai.openai.api.OpenAiApi;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * OpenAI LLM Provider —— 通过 Spring AI OpenAI 接入 GPT 模型（保底方案）。
 *
 * <p>特点：
 * <ul>
 *   <li>支持 chat、chatWithTools（Function Calling）和 embed（text-embedding-3-small）</li>
 *   <li>默认禁用（{@code app.llm.openai.enabled=false}），作为 MiniMax 和 Claude 均失败时的最后保底</li>
 *   <li>使用 Spring AI OpenAiChatModel 和 OpenAiEmbeddingModel，与 Claude Provider 结构对称</li>
 * </ul>
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.llm.openai.enabled", havingValue = "true", matchIfMissing = false)
public class OpenAILLMProvider implements LLMProvider {

    private final OpenAiChatModel openAiChatModel;           // Spring AI GPT 聊天客户端
    private final OpenAiEmbeddingModel openAiEmbeddingModel; // Spring AI GPT 嵌入客户端
    private final ObjectMapper objectMapper;                  // JSON 解析（工具参数）
    private final AtomicBoolean healthy = new AtomicBoolean(true);

    @Override
    public String getName() { return "openai"; }

    @Override
    public boolean isHealthy() { return healthy.get(); }

    /** 普通对话：转换消息格式，调用 GPT 模型 */
    @Override
    public ChatResponse chat(ChatRequest request) {
        try {
            List<Message> messages = convertMessages(request);
            var response = openAiChatModel.call(new Prompt(messages));
            healthy.set(true);
            return ChatResponse.builder()
                    .content(response.getResult().getOutput().getText())
                    .stopReason("end_turn")
                    .build();
        } catch (Exception e) {
            log.error("OpenAI chat error: {}", e.getMessage());
            healthy.set(false);
            throw new RuntimeException("OpenAI provider error: " + e.getMessage(), e);
        }
    }

    /**
     * 工具调用对话：将工具定义转换为 OpenAI FunctionTool 格式，
     * 附加到 OpenAiChatOptions 传入 GPT 模型。
     */
    @Override
    public ChatResponse chatWithTools(ChatRequest request) {
        if (request.getTools() == null || request.getTools().isEmpty()) {
            return chat(request);
        }
        try {
            // 将内部 ToolDefinition 转换为 OpenAI API 的 FunctionTool 格式
            List<OpenAiApi.FunctionTool> functionTools = request.getTools().stream()
                    .map(this::toOpenAiFunctionTool)
                    .toList();

            OpenAiChatOptions options = OpenAiChatOptions.builder()
                    .tools(functionTools)
                    .build();

            List<Message> messages = convertMessages(request);
            var response = openAiChatModel.call(new Prompt(messages, options));
            healthy.set(true);

            AssistantMessage output = response.getResult().getOutput();
            List<ToolCall> toolCalls = parseToolCalls(output.getToolCalls());

            return ChatResponse.builder()
                    .content(output.getText())
                    .toolCalls(toolCalls)
                    .stopReason(toolCalls.isEmpty() ? "end_turn" : "tool_use")
                    .build();
        } catch (Exception e) {
            log.error("OpenAI chatWithTools error: {}", e.getMessage());
            healthy.set(false);
            throw new RuntimeException("OpenAI provider error: " + e.getMessage(), e);
        }
    }

    /** 文本向量化：使用 text-embedding-3-small（1536 维，与 pgvector 兼容） */
    @Override
    public float[] embed(String text) {
        try {
            float[] embedding = openAiEmbeddingModel.embed(text);
            healthy.set(true);
            return embedding;
        } catch (Exception e) {
            log.error("OpenAI embed error: {}", e.getMessage());
            healthy.set(false);
            throw new RuntimeException("OpenAI embedding error: " + e.getMessage(), e);
        }
    }

    /** 将内部 ToolDefinition 转换为 OpenAI API 的 FunctionTool 格式（含函数名、描述、参数 Schema） */
    private OpenAiApi.FunctionTool toOpenAiFunctionTool(ToolDefinition tool) {
        try {
            String paramsJson = tool.getParametersSchema() != null
                    ? objectMapper.writeValueAsString(tool.getParametersSchema())
                    : "{\"type\":\"object\",\"properties\":{}}";
            return new OpenAiApi.FunctionTool(
                    OpenAiApi.FunctionTool.Type.FUNCTION,
                    new OpenAiApi.FunctionTool.Function(
                            tool.getDescription(), tool.getName(), paramsJson));
        } catch (Exception e) {
            log.warn("Failed to convert tool {} to OpenAI format: {}", tool.getName(), e.getMessage());
            return new OpenAiApi.FunctionTool(
                    OpenAiApi.FunctionTool.Type.FUNCTION,
                    new OpenAiApi.FunctionTool.Function(
                            tool.getDescription(), tool.getName(),
                            "{\"type\":\"object\",\"properties\":{}}"));
        }
    }

    /** 将 Spring AI 工具调用格式转换为内部 ToolCall 格式，解析参数 JSON 字符串 */
    private List<ToolCall> parseToolCalls(List<AssistantMessage.ToolCall> springToolCalls) {
        if (springToolCalls == null) return List.of();
        return springToolCalls.stream().map(tc -> {
            try {
                JsonNode args = objectMapper.readTree(tc.arguments());
                return ToolCall.builder().id(tc.id()).name(tc.name()).arguments(args).build();
            } catch (Exception e) {
                log.warn("Failed to parse tool call arguments for {}: {}", tc.name(), e.getMessage());
                return ToolCall.builder().id(tc.id()).name(tc.name()).build();
            }
        }).toList();
    }

    /** 将内部 ChatMessage 列表转换为 Spring AI Message 列表 */
    private List<Message> convertMessages(ChatRequest request) {
        List<Message> messages = new ArrayList<>();
        if (request.getSystemPrompt() != null) {
            messages.add(new SystemMessage(request.getSystemPrompt()));
        }
        for (ChatMessage msg : request.getMessages()) {
            messages.add(switch (msg.getRole()) {
                case USER -> new UserMessage(msg.getContent());
                case ASSISTANT -> new AssistantMessage(msg.getContent());
                case SYSTEM -> new SystemMessage(msg.getContent());
                default -> new UserMessage(msg.getContent());
            });
        }
        return messages;
    }
}

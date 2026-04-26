package com.medops.llm.provider;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.medops.llm.LLMProvider;
import com.medops.llm.model.*;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * MiniMax LLM Provider（首选大模型提供商）。
 *
 * <p>接入两个 API 端点：
 * <ul>
 *   <li><b>Chat</b>：POST /text/chatcompletion_v2（OpenAI 兼容格式，支持 Function Calling）</li>
 *   <li><b>Embedding</b>：POST /embeddings（专用嵌入端点，embo-01 产出 1536 维向量）</li>
 * </ul>
 *
 * <p>健康状态管理：调用成功时标记 healthy=true，失败时标记 false。
 * LLMRouter 通过 isHealthy() 判断是否跳过该 Provider 进行故障转移。
 *
 * <p>仅当配置 {@code app.llm.minimax.enabled=true} 时才注入 Spring 容器。
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "app.llm.minimax.enabled", havingValue = "true", matchIfMissing = false)
public class MiniMaxLLMProvider implements LLMProvider {

    private final ObjectMapper objectMapper;  // JSON 构建和解析
    private final RestClient restClient;      // Spring 6 同步 HTTP 客户端
    private final String model;              // 对话模型名（如 MiniMax-M2.7）
    private final String embeddingModel;     // 嵌入模型名（如 embo-01，产出 1536 维）
    private final double temperature;        // 默认 temperature（越低输出越稳定）
    private final int maxTokens;             // 单次最大输出 token 数
    // AtomicBoolean 保证多线程并发调用时健康状态更新的原子性
    private final AtomicBoolean healthy = new AtomicBoolean(true);

    public MiniMaxLLMProvider(
            ObjectMapper objectMapper,
            // 优先从 app.llm.minimax.api-key 读取，其次从环境变量 MINIMAX_API_KEY 读取
            @Value("${app.llm.minimax.api-key:${MINIMAX_API_KEY:}}") String apiKey,
            @Value("${app.llm.minimax.base-url:https://api.minimax.chat/v1}") String baseUrl,
            @Value("${app.llm.minimax.model:MiniMax-M2.7}") String model,
            @Value("${app.llm.minimax.embedding-model:embo-01}") String embeddingModel,
            @Value("${app.llm.minimax.temperature:0.1}") double temperature,
            @Value("${app.llm.minimax.max-tokens:4096}") int maxTokens) {
        this.objectMapper = objectMapper;
        this.model = model;
        this.embeddingModel = embeddingModel;
        this.temperature = temperature;
        this.maxTokens = maxTokens;
        // 构建 RestClient，预设 Bearer Token 认证头和 Content-Type
        this.restClient = RestClient.builder()
                .baseUrl(baseUrl)
                .defaultHeader("Authorization", "Bearer " + apiKey)
                .defaultHeader("Content-Type", MediaType.APPLICATION_JSON_VALUE)
                .build();
    }

    /** Provider 名称，与 LLMRouter 中的 PROVIDER_ORDER 列表对应 */
    @Override
    public String getName() { return "minimax"; }

    /** 返回当前健康状态，供 LLMRouter 决定是否跳过此 Provider */
    @Override
    public boolean isHealthy() { return healthy.get(); }

    /** 普通对话（无工具）：直接调用 doChat，不传入工具定义 */
    @Override
    public ChatResponse chat(ChatRequest request) {
        return doChat(request, false);
    }

    /** 工具调用对话（Function Calling）：若请求含工具定义则附加到请求体 */
    @Override
    public ChatResponse chatWithTools(ChatRequest request) {
        if (request.getTools() == null || request.getTools().isEmpty()) {
            return chat(request); // 无工具时退化为普通对话
        }
        return doChat(request, true);
    }

    /**
     * 文本向量化（Embedding）：将文本转换为 1536 维浮点向量，存入 pgvector 用于语义检索。
     * MiniMax embo-01 输出维度与 PostgreSQL pgvector(1536) 兼容，无需额外转换。
     */
    @Override
    public float[] embed(String text) {
        try {
            ObjectNode body = objectMapper.createObjectNode();
            body.put("model", embeddingModel);
            ArrayNode textsArray = body.putArray("texts");
            textsArray.add(text); // 当前每次只嵌入一段文本，可批量化优化
            body.put("type", "db"); // "db" 表示用于数据库存储的嵌入类型（区别于 query 类型）

            JsonNode response = restClient.post()
                    .uri("/embeddings")
                    .body(body)
                    .retrieve()
                    .body(JsonNode.class);

            healthy.set(true); // 调用成功，标记健康
            if (response == null || !response.has("vectors") || response.get("vectors").isEmpty()) {
                throw new RuntimeException("MiniMax embeddings: empty vectors in response");
            }
            // 解析返回的第一个向量（对应 texts[0]）
            JsonNode vector = response.get("vectors").get(0);
            float[] result = new float[vector.size()]; // 维度为 1536
            for (int i = 0; i < vector.size(); i++) {
                result[i] = (float) vector.get(i).asDouble(); // double → float 精度损失可接受
            }
            return result;
        } catch (Exception e) {
            log.error("MiniMax embed error: {}", e.getMessage());
            healthy.set(false); // 标记不健康，LLMRouter 将切换到备选 Provider
            throw new RuntimeException("MiniMax embedding error: " + e.getMessage(), e);
        }
    }

    /**
     * 核心对话调用：构建请求体 → HTTP POST → 解析响应。
     *
     * @param withTools true 时在请求体中附加工具定义，触发 Function Calling
     */
    private ChatResponse doChat(ChatRequest request, boolean withTools) {
        try {
            ObjectNode body = buildChatRequestBody(request, withTools);

            JsonNode response = restClient.post()
                    .uri("/text/chatcompletion_v2") // MiniMax OpenAI 兼容 Chat Completion 端点
                    .body(body)
                    .retrieve()
                    .body(JsonNode.class);

            healthy.set(true); // 成功标记健康
            return parseChatResponse(response);
        } catch (Exception e) {
            log.error("MiniMax chat error: {}", e.getMessage());
            healthy.set(false); // 失败标记不健康，触发 LLMRouter 故障转移
            throw new RuntimeException("MiniMax provider error: " + e.getMessage(), e);
        }
    }

    /**
     * 构建 Chat Completion 请求体（OpenAI 兼容格式）。
     * 消息顺序：system → 历史消息（含 tool 消息）→ 最新用户消息。
     * 工具定义（withTools=true）附加到 tools 数组，tool_choice="auto" 让模型自主决定是否调用。
     */
    private ObjectNode buildChatRequestBody(ChatRequest request, boolean withTools) {
        ObjectNode body = objectMapper.createObjectNode();
        // 优先使用请求中的模型名，否则用配置默认值
        body.put("model", request.getModel() != null && !request.getModel().isBlank() ? request.getModel() : model);
        // 优先使用请求中的 temperature，否则用配置默认值（0.1 确保诊断输出稳定）
        body.put("temperature", request.getTemperature() > 0 ? request.getTemperature() : temperature);
        body.put("max_tokens", request.getMaxTokens() > 0 ? request.getMaxTokens() : maxTokens);

        ArrayNode messages = body.putArray("messages");
        // 注入 system 提示词（角色定义和行为约束）
        if (request.getSystemPrompt() != null && !request.getSystemPrompt().isBlank()) {
            ObjectNode sys = messages.addObject();
            sys.put("role", "system");
            sys.put("content", request.getSystemPrompt());
        }
        // 追加历史对话消息（用于多轮对话上下文）
        if (request.getMessages() != null) {
            for (ChatMessage msg : request.getMessages()) {
                ObjectNode m = messages.addObject();
                m.put("role", roleFor(msg.getRole())); // 枚举转字符串
                m.put("content", msg.getContent() == null ? "" : msg.getContent());
                // TOOL 消息须附带 tool_call_id，MiniMax 用此字段关联工具调用和结果
                if (msg.getRole() == ChatMessage.Role.TOOL && msg.getToolCallId() != null) {
                    m.put("tool_call_id", msg.getToolCallId());
                }
            }
        }

        // 附加工具定义（Function Calling），格式遵循 OpenAI 规范
        if (withTools && request.getTools() != null) {
            ArrayNode tools = body.putArray("tools");
            for (ToolDefinition tool : request.getTools()) {
                ObjectNode t = tools.addObject();
                t.put("type", "function");
                ObjectNode fn = t.putObject("function");
                fn.put("name", tool.getName());
                fn.put("description", tool.getDescription());
                // parameters 为 JSON Schema 格式，描述工具参数结构
                fn.set("parameters", tool.getParametersSchema() != null
                        ? tool.getParametersSchema()
                        : objectMapper.createObjectNode().put("type", "object"));
            }
            body.put("tool_choice", "auto"); // "auto" 让模型自行决定是否调用工具
        }
        return body;
    }

    /**
     * 解析 Chat Completion 响应，提取文本内容和工具调用列表。
     * MiniMax 响应格式与 OpenAI 兼容：choices[0].message.content + tool_calls。
     */
    private ChatResponse parseChatResponse(JsonNode response) {
        if (response == null || !response.has("choices") || response.get("choices").isEmpty()) {
            return ChatResponse.builder().content("").stopReason("end_turn").build();
        }
        JsonNode choice = response.get("choices").get(0); // 取第一个候选输出
        JsonNode message = choice.get("message");
        // 提取文本内容（工具调用时 content 可能为 null）
        String content = message != null && message.has("content") && !message.get("content").isNull()
                ? message.get("content").asText() : "";
        String finishReason = choice.has("finish_reason")
                ? choice.get("finish_reason").asText("end_turn") : "end_turn";

        // 解析工具调用列表（Function Calling 响应）
        List<ToolCall> toolCalls = new ArrayList<>();
        if (message != null && message.has("tool_calls") && message.get("tool_calls").isArray()) {
            for (JsonNode tc : message.get("tool_calls")) {
                JsonNode fn = tc.get("function");
                if (fn == null) continue;
                // arguments 是 JSON 字符串，需再次解析为 JsonNode
                String rawArgs = fn.has("arguments") ? fn.get("arguments").asText("{}") : "{}";
                JsonNode args;
                try {
                    args = objectMapper.readTree(rawArgs);
                } catch (Exception e) {
                    log.warn("Failed to parse MiniMax tool_call arguments: {}", e.getMessage());
                    args = objectMapper.createObjectNode(); // 解析失败时用空对象兜底
                }
                toolCalls.add(ToolCall.builder()
                        .id(tc.has("id") ? tc.get("id").asText() : null) // tool_call_id
                        .name(fn.has("name") ? fn.get("name").asText() : null)
                        .arguments(args)
                        .build());
            }
        }

        ChatResponse.ChatResponseBuilder builder = ChatResponse.builder()
                .content(content)
                .toolCalls(toolCalls)
                // 有工具调用时 stopReason 设为 "tool_use"，便于 Agent 识别并执行工具
                .stopReason(toolCalls.isEmpty() ? finishReason : "tool_use");

        // 解析 token 用量（用于成本统计和 Prometheus 指标）
        if (response.has("usage")) {
            JsonNode usage = response.get("usage");
            builder.usage(ChatResponse.TokenUsage.builder()
                    .inputTokens(usage.has("prompt_tokens") ? usage.get("prompt_tokens").asInt() : 0)
                    .outputTokens(usage.has("completion_tokens") ? usage.get("completion_tokens").asInt() : 0)
                    .build());
        }
        if (response.has("model")) {
            builder.modelId(response.get("model").asText()); // 记录实际使用的模型版本
        }
        return builder.build();
    }

    /** 将内部角色枚举转换为 MiniMax/OpenAI API 要求的字符串格式 */
    private static String roleFor(ChatMessage.Role role) {
        return switch (role) {
            case USER -> "user";
            case ASSISTANT -> "assistant";
            case SYSTEM -> "system";
            case TOOL -> "tool";
        };
    }
}

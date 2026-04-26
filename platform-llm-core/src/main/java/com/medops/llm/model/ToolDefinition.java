package com.medops.llm.model;

import com.fasterxml.jackson.databind.JsonNode;
import lombok.Builder;
import lombok.Data;

/**
 * 工具定义 —— 描述可供 LLM 调用的工具的元数据。
 *
 * <p>在 Function Calling 请求中传入 LLM，让 LLM 了解有哪些工具可用，
 * 以及每个工具的功能和参数约束，从而决定是否调用及如何生成参数。
 *
 * <p>parametersSchema 为 JSON Schema Draft-7 格式，由 ToolDefinitionBuilder
 * 从 @ToolParam 注解自动生成，无需手动维护。
 */
@Data
@Builder
public class ToolDefinition {
    private String name;              // 工具名称（需唯一，LLM 用此名称请求调用）
    private String description;       // 工具功能描述（LLM 依据此描述判断何时使用该工具）
    private JsonNode parametersSchema; // 参数 JSON Schema（描述参数类型、必填项、取值范围）
}

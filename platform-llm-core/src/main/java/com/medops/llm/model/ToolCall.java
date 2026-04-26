package com.medops.llm.model;

import com.fasterxml.jackson.databind.JsonNode;
import lombok.Builder;
import lombok.Data;

/**
 * LLM 工具调用请求 —— 表示 LLM 在 Function Calling 响应中请求执行的单个工具调用。
 *
 * <p>由 LLM Provider 从响应中解析生成，ToolExecutor 根据 name 查找工具，
 * 根据 arguments 映射参数并通过反射执行。
 */
@Data
@Builder
public class ToolCall {
    private String id;          // 工具调用唯一 ID（Provider 生成，用于关联工具结果消息）
    private String name;        // 工具名称（与 @AgentTool.name 对应，ToolRegistry 中查找）
    private JsonNode arguments; // 工具参数（JSON 对象，LLM 根据工具 Schema 生成的具体参数值）
}

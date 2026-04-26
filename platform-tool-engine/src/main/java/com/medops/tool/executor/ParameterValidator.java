package com.medops.tool.executor;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.medops.common.util.JsonSchemaValidator;
import com.medops.tool.registry.ToolDefinitionEntry;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * 工具参数验证器 —— 基于工具注册时自动生成的 JSON Schema 验证 LLM 传入的参数。
 *
 * <p>验证失败时抛出 IllegalArgumentException，ToolExecutor 捕获后返回 INVALID_PARAMS 错误结果，
 * 不会进入实际工具执行，避免因参数错误导致危险操作。
 */
@Component
@RequiredArgsConstructor
public class ParameterValidator {

    private final JsonSchemaValidator schemaValidator; // JSON Schema Draft-7 验证器
    private final ObjectMapper objectMapper;           // Map → JsonNode 转换

    /**
     * 验证工具参数是否符合工具定义的 JSON Schema。
     * params 为空时使用空 Map（部分工具允许无参调用）。
     *
     * @throws IllegalArgumentException 参数不合法时抛出，包含详细错误描述
     */
    public void validate(ToolDefinitionEntry tool, Map<String, Object> params) {
        JsonNode schema = tool.getParametersSchema();
        // 将 Map 参数转换为 JsonNode 便于 Schema 验证
        JsonNode paramsNode = objectMapper.valueToTree(params != null ? params : Map.of());
        JsonSchemaValidator.ValidationResult result = schemaValidator.validate(schema, paramsNode);
        if (!result.valid()) {
            throw new IllegalArgumentException(
                    "Invalid parameters for tool '" + tool.getName() + "': " + result.errorMessage());
        }
    }
}

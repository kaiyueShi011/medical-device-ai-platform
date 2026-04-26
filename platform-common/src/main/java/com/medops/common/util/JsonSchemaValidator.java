package com.medops.common.util;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.networknt.schema.JsonSchema;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SpecVersion;
import com.networknt.schema.ValidationMessage;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Set;
import java.util.stream.Collectors;

/**
 * JSON Schema 验证器 —— 基于 JSON Schema Draft-7 规范验证工具参数合法性。
 *
 * <p>工具参数 Schema 由 @ToolParam 注解元数据自动生成（见 ToolDefinitionBuilder），
 * 此验证器确保 LLM 生成的参数符合工具定义的约束（类型、必填、取值范围等）。
 */
@Component
@RequiredArgsConstructor
public class JsonSchemaValidator {

    private final ObjectMapper objectMapper;

    /**
     * 验证 data 是否符合指定的 JSON Schema。
     *
     * @param schema JSON Schema 节点（Draft-7 格式，由 ToolDefinitionBuilder 生成）
     * @param data   待验证的数据节点（工具调用参数 Map 转换而来）
     * @return ValidationResult.ok() 表示通过，ValidationResult.fail(msg) 包含所有验证错误
     */
    public ValidationResult validate(JsonNode schema, JsonNode data) {
        try {
            // 使用 networknt/json-schema-validator 进行 Draft-7 规范验证
            JsonSchemaFactory factory = JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V7);
            JsonSchema jsonSchema = factory.getSchema(schema);
            Set<ValidationMessage> errors = jsonSchema.validate(data);
            if (errors.isEmpty()) {
                return ValidationResult.ok();
            }
            // 将所有验证错误合并为单条错误消息，便于日志记录和异常抛出
            String errorMsg = errors.stream()
                    .map(ValidationMessage::getMessage)
                    .collect(Collectors.joining("; "));
            return ValidationResult.fail(errorMsg);
        } catch (Exception e) {
            return ValidationResult.fail("Schema validation error: " + e.getMessage());
        }
    }

    /**
     * 验证结果值对象：valid=true 表示通过，false 表示失败并携带错误消息。
     * 使用 record 确保不可变性，工厂方法提供语义清晰的创建方式。
     */
    public record ValidationResult(boolean valid, String errorMessage) {
        public static ValidationResult ok() { return new ValidationResult(true, null); }
        public static ValidationResult fail(String msg) { return new ValidationResult(false, msg); }
    }
}

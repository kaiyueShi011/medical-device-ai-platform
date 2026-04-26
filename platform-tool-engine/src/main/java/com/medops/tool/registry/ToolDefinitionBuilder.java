package com.medops.tool.registry;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.medops.tool.annotation.AgentTool;
import com.medops.tool.annotation.ToolParam;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.lang.reflect.Method;
import java.lang.reflect.Parameter;

/**
 * 工具定义构建器 —— 从 @AgentTool 和 @ToolParam 注解自动生成工具元数据。
 *
 * <p>核心功能：从方法反射信息和注解元数据构建 ToolDefinitionEntry，
 * 包括从 @ToolParam 注解自动生成 JSON Schema（无需手动维护 Schema）。
 */
@Component
@RequiredArgsConstructor
public class ToolDefinitionBuilder {

    private final ObjectMapper objectMapper; // 构建 JSON Schema 节点

    /**
     * 构建工具定义条目，包含运行时执行所需的所有信息。
     *
     * @param bean       工具所在的 Spring Bean 实例（反射调用时需要）
     * @param method     工具对应的 Java 方法（反射调用执行体）
     * @param annotation 方法上的 @AgentTool 注解（提供名称、描述、风险等级等）
     */
    public ToolDefinitionEntry build(Object bean, Method method, AgentTool annotation) {
        ObjectNode schema = buildJsonSchema(method); // 从参数注解自动生成 JSON Schema
        return ToolDefinitionEntry.builder()
                .name(annotation.name())
                .description(annotation.description())
                .riskLevel(annotation.riskLevel())
                .requiresApproval(annotation.requiresApproval())
                .idempotent(annotation.idempotent())
                .timeoutSeconds(annotation.timeoutSeconds())
                .parametersSchema(schema) // LLM Function Calling 使用的参数 Schema
                .bean(bean)               // Bean 实例（反射 method.invoke(bean, args) 需要）
                .method(method)           // 具体方法（反射调用）
                .build();
    }

    /**
     * 从方法参数的 @ToolParam 注解自动生成 JSON Schema（Draft-7 格式）。
     * 只处理有 @ToolParam 注解的参数，无注解的参数跳过。
     */
    private ObjectNode buildJsonSchema(Method method) {
        ObjectNode schema = objectMapper.createObjectNode();
        schema.put("type", "object");
        ObjectNode properties = schema.putObject("properties"); // 参数属性定义
        ArrayNode required = schema.putArray("required");       // 必填参数列表

        for (Parameter param : method.getParameters()) {
            ToolParam tp = param.getAnnotation(ToolParam.class);
            if (tp == null) continue; // 无注解的参数跳过（如 Spring 注入的依赖）

            // 每个参数生成一个属性定义：类型 + 描述
            ObjectNode propDef = properties.putObject(tp.name());
            propDef.put("type", tp.type());           // JSON Schema 类型（string/integer 等）
            propDef.put("description", tp.description()); // 参数功能描述

            if (tp.required()) {
                required.add(tp.name()); // 必填参数添加到 required 数组
            }
        }
        return schema;
    }
}

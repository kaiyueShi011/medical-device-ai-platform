package com.medops.tool.annotation;

import java.lang.annotation.*;

/**
 * 工具参数注解 —— 标记工具方法的参数，用于自动生成 JSON Schema。
 *
 * <p>ToolDefinitionBuilder 在注册工具时扫描此注解，自动构建 JSON Schema，
 * 传递给 LLM 让其了解参数的名称、类型、是否必填和功能描述，
 * 从而生成符合要求的工具调用参数。
 *
 * <p>示例：
 * <pre>
 * public ToolResult searchLogs(
 *     {@literal @}ToolParam(name="device_id", description="设备ID") String deviceId,
 *     {@literal @}ToolParam(name="lines", description="返回行数", required=false, type="integer") Integer lines)
 * </pre>
 */
@Target(ElementType.PARAMETER)     // 只能标注在方法参数上
@Retention(RetentionPolicy.RUNTIME) // 运行时保留（反射读取）
@Documented
public @interface ToolParam {
    /** 参数名称（对应 JSON Schema 中的属性名，LLM 生成参数时使用此名称） */
    String name();
    /** 参数功能描述（帮助 LLM 理解参数含义，应包含取值范围或格式说明） */
    String description();
    /** 是否必填（false=可选参数，LLM 可以不传，默认 true） */
    boolean required() default true;
    /** 默认值（可选参数未传时的默认值，当前仅用于文档，运行时需手动处理） */
    String defaultValue() default "";
    /** JSON Schema 类型（"string"/"integer"/"boolean"/"number"/"array"/"object"，默认 "string"） */
    String type() default "string";
}

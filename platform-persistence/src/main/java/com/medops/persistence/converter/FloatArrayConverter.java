package com.medops.persistence.converter;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/**
 * FloatArrayConverter —— float[] 与 PostgreSQL pgvector 字符串格式之间的 JPA 类型转换器。
 *
 * <p>pgvector 扩展要求向量以 "[f1,f2,f3,...]" 格式的字符串存储在 TEXT/VARCHAR 列中，
 * 而 Java 实体层希望直接操作 float[]。此转换器桥接两者，让上层代码无需感知序列化细节。
 *
 * <p>选择手工实现字符串拼接而非 JSON 序列化：pgvector 对格式有严格要求（方括号 + 逗号分隔，
 * 无空格），手工拼接能精确控制输出格式且无第三方依赖。
 * autoApply=false（默认），需要在实体字段上显式标注 @Convert(converter=FloatArrayConverter.class)，
 * 避免对所有 float[] 字段产生意外影响。
 */
@Converter
public class FloatArrayConverter implements AttributeConverter<float[], String> {

    /**
     * 将 float[] 序列化为 pgvector 期望的字符串格式 "[f1,f2,...]"。
     * null 或空数组返回 null，数据库列允许为 null（表示尚未生成嵌入）。
     */
    @Override
    public String convertToDatabaseColumn(float[] attribute) {
        if (attribute == null || attribute.length == 0) return null;
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < attribute.length; i++) {
            if (i > 0) sb.append(",");
            sb.append(attribute[i]);
        }
        sb.append("]");
        return sb.toString();
    }

    /**
     * 将数据库中存储的向量字符串反序列化为 float[]。
     * 先去除方括号和空白字符，再按逗号分割并逐个解析，兼容 pgvector 读出时可能携带的空格。
     */
    @Override
    public float[] convertToEntityAttribute(String dbData) {
        if (dbData == null || dbData.isBlank()) return null;
        // 去除方括号和所有空白，得到纯数字逗号串
        String stripped = dbData.replaceAll("[\\[\\]\\s]", "");
        if (stripped.isEmpty()) return new float[0];
        String[] parts = stripped.split(",");
        float[] result = new float[parts.length];
        for (int i = 0; i < parts.length; i++) {
            result[i] = Float.parseFloat(parts[i].trim());
        }
        return result;
    }
}

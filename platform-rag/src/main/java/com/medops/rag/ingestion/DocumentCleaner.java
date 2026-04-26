package com.medops.rag.ingestion;

import org.springframework.stereotype.Component;

import java.util.regex.Pattern;

/**
 * DocumentCleaner —— 文档入库前的清洗与脱敏预处理器。
 *
 * <p>承担两个职责：
 * 1. 格式规范化：移除控制字符、规范化多余空白，减少嵌入模型处理噪声；
 * 2. PII 脱敏：替换身份证号、手机号、患者姓名等敏感信息，防止将患者个人数据
 *    写入向量数据库后被 RAG 召回并暴露给无权限的用户。
 *
 * <p>脱敏采用 REDACTED 占位符而非直接删除，保留了文本结构和语义上下文，
 * 确保嵌入后的向量仍能反映文档的主题语义。
 * 正则模式在类加载时编译为静态字段，避免每次 clean() 调用重复编译的开销。
 */
@Component
public class DocumentCleaner {

    // 中国大陆居民身份证号：17位数字 + 1位数字或X
    private static final Pattern CHINESE_ID = Pattern.compile("\\b\\d{17}[\\dXx]\\b");
    // 中国手机号：1开头、第二位3-9、共11位，使用前后向零宽断言排除纯数字串中间的匹配
    private static final Pattern PHONE = Pattern.compile("(?<!\\d)1[3-9]\\d{9}(?!\\d)");
    // 患者姓名：紧跟在"患者/病人/patient"标签后的中文或英文姓名
    private static final Pattern PATIENT_NAME = Pattern.compile(
            "(?i)(患者|病人|patient)[\\s：:]+[\\u4e00-\\u9fa5a-zA-Z]{2,6}");

    /**
     * 对原始文档内容进行清洗和脱敏处理。
     * 处理顺序：控制字符 → 空白规范化 → PII 替换，顺序不能随意调换
     * （必须先清理控制字符，才能正确识别空白模式）。
     */
    public String clean(String raw) {
        if (raw == null) return "";
        String cleaned = raw;
        // 移除 ASCII 控制字符，但保留 \t（0x09）和 \n（0x0A）\r（0x0D）用于格式化
        cleaned = cleaned.replaceAll("[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F\\x7F]", "");
        // 将连续 3 个以上空格/制表符压缩为 2 个，避免嵌入时产生大量无意义 token
        cleaned = cleaned.replaceAll("[ \\t]{3,}", "  ");
        // 超过 3 个连续空行压缩为 2 个，保留段落结构
        cleaned = cleaned.replaceAll("\\n{4,}", "\n\n");
        // 依次脱敏各类 PII，替换为明确的占位符便于审计
        cleaned = CHINESE_ID.matcher(cleaned).replaceAll("[ID-REDACTED]");
        cleaned = PHONE.matcher(cleaned).replaceAll("[PHONE-REDACTED]");
        cleaned = PATIENT_NAME.matcher(cleaned).replaceAll("[PATIENT-REDACTED]");
        return cleaned.trim();
    }
}

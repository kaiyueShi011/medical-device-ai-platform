package com.medops.security.guardrail;

import org.springframework.stereotype.Component;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 敏感数据过滤器 —— 检测输入中是否包含医疗场景下的 PII 和敏感信息。
 *
 * <p>检测类别（医疗行业合规要求）：
 * <ul>
 *   <li>中国居民身份证号（18位）</li>
 *   <li>手机号码（1开头的11位号码）</li>
 *   <li>患者姓名相关信息（"患者: 张三" 等模式）</li>
 *   <li>住院号/门诊号/病案号</li>
 *   <li>医保卡号（17-18位社会保障号）</li>
 *   <li>医院内网 IP 地址（私有网段）</li>
 *   <li>数据库连接字符串（JDBC URL）</li>
 *   <li>医护人员工号</li>
 * </ul>
 *
 * <p>在 GuardrailChain 中排第 2 位（order=2），在提示词注入检测之后执行。
 */
@Component
public class SensitiveDataFilter implements InputGuardrail {

    // 预编译正则表达式（启动时编译一次，运行时复用，性能优于每次编译）
    private static final List<Pattern> SENSITIVE_PATTERNS = List.of(
        // 中国居民身份证号（17位数字+1位数字或X）
        Pattern.compile("\\b\\d{17}[\\dXx]\\b"),
        // 中国手机号（1[3-9]开头，共11位）
        Pattern.compile("(?<!\\d)1[3-9]\\d{9}(?!\\d)"),
        // 患者姓名信息（如"患者: 张三"，防止 PHI 泄露）
        Pattern.compile("(?i)(patient|病人|患者)[^\\n]{0,20}(name|姓名)[：:][^\\n]{0,20}"),
        // 住院/门诊/病案号
        Pattern.compile("(?i)(住院号|门诊号|病案号)[：:\\s]\\d{6,12}"),
        // 医保卡号/社会保障号（17-18位）
        Pattern.compile("(?<![\\d])[1-9]\\d{16,17}(?![\\d])"),
        // 医院内网私有 IP（防止内网地址暴露）
        Pattern.compile("\\b(192\\.168|10\\.\\d{1,3}|172\\.(1[6-9]|2\\d|3[01]))\\.\\d{1,3}\\.\\d{1,3}\\b"),
        // JDBC 数据库连接字符串（防止数据库凭证泄露）
        Pattern.compile("(?i)jdbc:[a-z]+://[^\\s]+"),
        // 医护人员工号（4-10位字母数字组合）
        Pattern.compile("(?i)(工号|员工号|职工号)[：:\\s][A-Z0-9]{4,10}")
    );

    @Override
    public GuardrailResult validate(String input) {
        if (input == null || input.isBlank()) return GuardrailResult.pass();
        for (Pattern pattern : SENSITIVE_PATTERNS) {
            if (pattern.matcher(input).find()) {
                // 拦截：不在 detail 中包含具体匹配内容，防止敏感数据写入日志
                return GuardrailResult.block("SENSITIVE_DATA",
                        "Input may contain sensitive patient data");
            }
        }
        return GuardrailResult.pass();
    }

    /** 执行顺序第 2 位（在提示词注入检测之后执行） */
    @Override
    public int order() { return 2; }
}

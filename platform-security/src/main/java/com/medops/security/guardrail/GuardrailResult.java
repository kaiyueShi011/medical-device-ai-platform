package com.medops.security.guardrail;

/**
 * 护栏验证结果 —— 封装护栏检查的结论和拦截原因。
 *
 * <p>使用 Java record 确保结果对象不可变（验证完成后不可修改）。
 * 静态工厂方法提供语义清晰的创建方式。
 */
public record GuardrailResult(
        boolean passed,         // true=通过，false=被拦截
        String violationType,   // 违规类型（如 PROMPT_INJECTION、SENSITIVE_DATA），passed=true 时为 null
        String detail           // 拦截详情（用于日志记录和告警），passed=true 时为 null
) {
    /** 工厂方法：验证通过 */
    public static GuardrailResult pass() {
        return new GuardrailResult(true, null, null);
    }

    /**
     * 工厂方法：验证失败（拦截）。
     *
     * @param violationType 违规类型标识码（用于 Prometheus 指标标签和前端错误展示）
     * @param detail        拦截详情（记录日志，不对外暴露）
     */
    public static GuardrailResult block(String violationType, String detail) {
        return new GuardrailResult(false, violationType, detail);
    }
}

package com.medops.security.guardrail;

/**
 * 输入护栏接口 —— 定义单个安全检查规则的抽象契约。
 *
 * <p>所有护栏实现按 {@link #order()} 升序排列后在 GuardrailChain 中依次执行。
 * 任意护栏返回 block 结果时，链条立即终止（快速失败，不继续后续护栏）。
 */
public interface InputGuardrail {
    /**
     * 验证输入文本是否通过此护栏规则。
     *
     * @param input 用户输入的原始文本
     * @return GuardrailResult.pass() 表示通过，GuardrailResult.block() 表示拦截
     */
    GuardrailResult validate(String input);

    /** 护栏执行优先级（数字越小越先执行，安全检查应排在靠前位置） */
    int order();
}

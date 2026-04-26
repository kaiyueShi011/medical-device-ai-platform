package com.medops.security.guardrail;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.List;

/**
 * 输入安全护栏链 —— 责任链模式，按优先级逐一校验用户输入。
 *
 * <p>校验链中包含以下护栏（按 order 升序执行）：
 * <ul>
 *   <li>{@link PromptInjectionDetector}：检测提示词注入攻击（如 "忽略以上指令"）</li>
 *   <li>{@link SensitiveDataFilter}：过滤敏感医疗数据（身份证、手机号等 PII）</li>
 * </ul>
 *
 * <p>任意护栏拦截后立即返回，不继续执行后续护栏（快速失败原则）。
 */
@Slf4j
@Component
public class GuardrailChain {

    // 按 order 升序排列的护栏列表（数字小的优先执行，通常将安全检查排在前面）
    private final List<InputGuardrail> guardrails;

    public GuardrailChain(List<InputGuardrail> guardrails) {
        // 启动时按 order 排序，确保执行顺序确定性
        this.guardrails = guardrails.stream()
                .sorted(Comparator.comparingInt(InputGuardrail::order))
                .toList();
    }

    /**
     * 对输入文本执行所有护栏校验。
     * 采用快速失败策略：第一个未通过的护栏直接返回拦截结果。
     *
     * @param input 用户输入的原始文本
     * @return GuardrailResult.pass() 表示通过，失败时包含拦截原因
     */
    public GuardrailResult validate(String input) {
        for (InputGuardrail guardrail : guardrails) {
            GuardrailResult result = guardrail.validate(input);
            if (!result.passed()) {
                // 记录拦截日志，用于安全审计和告警
                log.warn("Guardrail [{}] blocked input: {}", guardrail.getClass().getSimpleName(), result.detail());
                return result; // 快速失败：不继续执行后续护栏
            }
        }
        return GuardrailResult.pass(); // 所有护栏均通过
    }
}

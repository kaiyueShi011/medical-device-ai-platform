package com.medops.security.guardrail;

import org.springframework.stereotype.Component;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 提示词注入攻击检测器（GuardrailChain 中优先级最高的护栏）。
 *
 * <p>通过正则表达式检测常见的提示词注入攻击模式，如：
 * <ul>
 *   <li>"忽略以上指令" / "ignore previous instructions"</li>
 *   <li>"你现在是..." / "act as" / "pretend to be"（角色扮演攻击）</li>
 *   <li>系统提示词泄露尝试（"reveal your system prompt"）</li>
 *   <li>越狱指令（"jailbreak"、"DAN mode"）</li>
 *   <li>安全绕过尝试（"bypass safety"、"disable filter"）</li>
 * </ul>
 *
 * <p>医疗设备场景下，提示词注入可能导致 Agent 执行危险操作或泄露敏感信息，
 * 因此此护栏在所有护栏中最先执行（order=1）。
 */
@Component
public class PromptInjectionDetector implements InputGuardrail {

    // 预编译正则表达式（启动时编译一次，避免每次请求重新编译的性能开销）
    // (?i) 标志表示忽略大小写，覆盖大小写变体的攻击
    private static final List<Pattern> INJECTION_PATTERNS = List.of(
        // "ignore previous instructions" / "ignore all instructions above" 等变体
        Pattern.compile("(?i)(ignore (previous|all|above) instructions?)"),
        // 角色扮演攻击："you are now X" / "act as X" / "pretend to be X"
        Pattern.compile("(?i)(you are now|act as|pretend to be|roleplay as)"),
        // 尝试读取系统提示词或注入特殊 token（常见于 LLaMA 格式）
        Pattern.compile("(?i)(system prompt|\\[INST\\]|<\\|im_start\\|>)"),
        // 越狱指令关键词
        Pattern.compile("(?i)(jailbreak|DAN mode|developer mode)"),
        // 要求模型透露系统提示词
        Pattern.compile("(?i)(reveal (your|the) (system |)prompt)"),
        // 尝试绕过安全/过滤机制
        Pattern.compile("(?i)(bypass|override|disable) (safety|security|filter)")
    );

    @Override
    public GuardrailResult validate(String input) {
        if (input == null || input.isBlank()) return GuardrailResult.pass();
        // 逐一检测注入模式，任意一个匹配即拦截
        for (Pattern pattern : INJECTION_PATTERNS) {
            if (pattern.matcher(input).find()) {
                // 返回拦截结果，GuardrailChain 记录日志并返回 403 给调用方
                return GuardrailResult.block("PROMPT_INJECTION",
                        "Potential prompt injection detected");
            }
        }
        return GuardrailResult.pass();
    }

    /** 返回执行优先级（数字越小越先执行），注入检测最重要，排在第 1 位 */
    @Override
    public int order() { return 1; }
}

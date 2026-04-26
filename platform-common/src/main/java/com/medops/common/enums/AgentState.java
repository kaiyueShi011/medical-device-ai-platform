package com.medops.common.enums;

/**
 * Agent 状态枚举 —— 定义诊断流程有限状态机的所有状态。
 *
 * <p>正常流转路径：
 * IDLE → ROUTING → PLANNING → EXECUTING → REFLECTING → DONE
 *
 * <p>异常/特殊路径：
 * <ul>
 *   <li>EXECUTING → APPROVAL_WAIT：遇到高风险工具需人工审批</li>
 *   <li>任意状态 → FAILED：发生不可恢复的错误</li>
 *   <li>ROUTING → TRADITIONAL_UI：意图分类为传统工单场景</li>
 * </ul>
 */
public enum AgentState {
    IDLE,           // 初始状态，会话刚创建时
    ROUTING,        // 路由中：RouterAgent 正在判断意图和安全校验
    PLANNING,       // 规划中：PlannerAgent 正在生成执行计划
    EXECUTING,      // 执行中：SupervisorAgent 正在逐步执行工具调用
    APPROVAL_WAIT,  // 审批等待：高风险工具触发人工审批，暂停执行
    REFLECTING,     // 反思中：ReflectionEngine 评估执行结果，决定是否继续
    DONE,           // 完成：所有步骤执行完毕，结论已合成
    FAILED,         // 失败：发生错误或人工升级场景
    TRADITIONAL_UI  // 传统工单：路由判断为非 AI 诊断场景，引导用户走工单系统
}

package com.medops.tool.registry;

import com.medops.tool.annotation.AgentTool;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;
import org.springframework.stereotype.Component;

import java.lang.reflect.Method;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 工具注册表 —— 在应用启动时扫描所有 @AgentTool 注解的方法并注册。
 *
 * <p>注册机制：
 * <ol>
 *   <li>实现 SmartInitializingSingleton：在所有 Spring Bean 初始化完成后执行扫描</li>
 *   <li>遍历所有 Bean 的公共方法，查找 @AgentTool 注解</li>
 *   <li>调用 ToolDefinitionBuilder 构建工具元数据并存入 ConcurrentHashMap</li>
 * </ol>
 *
 * <p>ConcurrentHashMap 保证并发读取时的线程安全（启动后只读，无写操作）。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ToolRegistry implements ApplicationContextAware, SmartInitializingSingleton {

    private final ToolDefinitionBuilder definitionBuilder;
    // 工具名 → 工具定义的映射表（ConcurrentHashMap 保证线程安全读取）
    private final Map<String, ToolDefinitionEntry> tools = new ConcurrentHashMap<>();
    private ApplicationContext applicationContext;

    @Override
    public void setApplicationContext(ApplicationContext ctx) throws BeansException {
        this.applicationContext = ctx;
    }

    /** 在所有 Bean 初始化完成后触发扫描（SmartInitializingSingleton 接口保证执行时机） */
    @Override
    public void afterSingletonsInstantiated() {
        scanAndRegister();
    }

    /**
     * 扫描所有 Spring Bean，查找标注 @AgentTool 的公共方法并注册。
     * 每找到一个工具就立即注册，启动完成后打印工具总数。
     */
    private void scanAndRegister() {
        String[] beanNames = applicationContext.getBeanDefinitionNames();
        for (String beanName : beanNames) {
            Object bean = applicationContext.getBean(beanName);
            for (Method method : bean.getClass().getMethods()) {
                AgentTool annotation = method.getAnnotation(AgentTool.class);
                if (annotation != null) {
                    // 构建工具定义（含 JSON Schema、风险等级、超时配置等元数据）
                    ToolDefinitionEntry entry = definitionBuilder.build(bean, method, annotation);
                    tools.put(annotation.name(), entry);
                    log.info("Registered AgentTool: {} [risk={}]", annotation.name(), annotation.riskLevel());
                }
            }
        }
        log.info("Total registered tools: {}", tools.size());
    }

    /** 按工具名查找工具定义（ToolExecutor 调用前的存在性检查） */
    public Optional<ToolDefinitionEntry> getTool(String name) {
        return Optional.ofNullable(tools.get(name));
    }

    /** 获取所有已注册工具的集合（PlannerAgent 构建工具列表提示词时调用） */
    public Collection<ToolDefinitionEntry> getAllTools() {
        return Collections.unmodifiableCollection(tools.values()); // 不可变集合，防止外部修改
    }

    /** 检查工具是否已注册（PlannerAgent 过滤 LLM 幻觉出的未知工具时调用） */
    public boolean exists(String name) {
        return tools.containsKey(name);
    }
}

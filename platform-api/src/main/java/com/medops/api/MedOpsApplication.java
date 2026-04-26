package com.medops.api;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 医疗设备 AI 运维平台应用入口。
 *
 * <p>关键配置说明：
 * <ul>
 *   <li>{@code @ComponentScan("com.medops")} - 扫描所有子模块的 Spring Bean，
 *       确保 platform-core、platform-persistence 等跨模块组件被正确注册</li>
 *   <li>{@code @EntityScan} / {@code @EnableJpaRepositories} - 与 PersistenceConfig 中保持一致，
 *       主类级别的声明作为兜底，防止模块加载顺序问题导致 JPA 初始化失败</li>
 *   <li>{@code @EnableAsync} - 启用异步执行，Agent 工具调用使用异步线程池执行，
 *       避免阻塞 HTTP 请求线程</li>
 *   <li>{@code @EnableScheduling} - 启用定时任务，用于设备心跳检测、
 *       告警超时检查等周期性运维任务</li>
 * </ul>
 */
@SpringBootApplication
@ComponentScan(basePackages = "com.medops")
@EntityScan(basePackages = "com.medops.persistence.entity")
@EnableJpaRepositories(basePackages = "com.medops.persistence.repository")
@EnableAsync
@EnableScheduling
public class MedOpsApplication {
    public static void main(String[] args) {
        SpringApplication.run(MedOpsApplication.class, args);
    }
}

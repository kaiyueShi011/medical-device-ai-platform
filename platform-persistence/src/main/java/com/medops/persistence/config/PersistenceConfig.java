package com.medops.persistence.config;

import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.transaction.annotation.EnableTransactionManagement;

/**
 * 持久层配置类，显式声明实体扫描路径和 JPA Repository 扫描路径。
 * 由于 platform-persistence 作为独立模块被 platform-api 依赖，
 * Spring Boot 自动扫描无法跨模块发现 entity 和 repository，
 * 因此需显式配置 basePackages 确保 Hibernate 正确注册实体和生成 Repository 代理
 */
@Configuration
@EnableTransactionManagement
@EntityScan(basePackages = "com.medops.persistence.entity")
@EnableJpaRepositories(basePackages = "com.medops.persistence.repository")
public class PersistenceConfig {
}

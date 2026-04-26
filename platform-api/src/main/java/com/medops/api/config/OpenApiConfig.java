package com.medops.api.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * OpenAPI（Swagger）文档配置，配置全局 API 文档元信息和统一鉴权方案。
 * addSecurityItem 将 bearerAuth 应用到所有接口，
 * 使 Swagger UI 中每个接口默认携带 JWT Token 认证要求，无需在每个接口重复声明
 */
@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI openAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("Medical Device AI Operations Platform API")
                        .description("AI Agent-powered medical device O&M diagnostics platform")
                        .version("1.0.0"))
                .addSecurityItem(new SecurityRequirement().addList("bearerAuth"))
                // 声明 HTTP Bearer Token 认证方案，格式为 JWT，对应前端 Authorization 头
                .schemaRequirement("bearerAuth", new SecurityScheme()
                        .type(SecurityScheme.Type.HTTP)
                        .scheme("bearer")
                        .bearerFormat("JWT"));
    }
}

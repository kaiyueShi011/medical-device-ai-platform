package com.medops.llm.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * LLM 提供商配置 —— 集中管理所有大模型提供商的连接和参数配置。
 *
 * <p>通过 @ConfigurationProperties 绑定 application.yml 中 app.llm.* 的配置项，
 * 支持环境变量覆盖（生产环境通过环境变量注入 API Key，不硬编码在配置文件中）。
 *
 * <p>默认优先级：MiniMax（enabled=true）> Claude（enabled=true）> OpenAI（enabled=false）
 */
@Data
@Configuration
@ConfigurationProperties(prefix = "app.llm")
public class LLMConfig {

    private MiniMaxConfig minimax = new MiniMaxConfig(); // MiniMax 配置（首选 Provider）
    private ClaudeConfig claude = new ClaudeConfig();    // Claude 配置（备用 Provider）
    private OpenAIConfig openai = new OpenAIConfig();    // OpenAI 配置（保底，默认关闭）

    /** MiniMax Provider 配置（中文对话能力强，embedding 维度与 pgvector 兼容） */
    @Data
    public static class MiniMaxConfig {
        private boolean enabled = true;                                   // 是否启用
        private String apiKey = "";                                       // API Key（生产须通过环境变量 MINIMAX_API_KEY 注入）
        private String baseUrl = "https://api.minimax.chat/v1";          // API 基础 URL
        private String model = "MiniMax-M2.7";                           // 对话模型（最新版）
        private String embeddingModel = "embo-01";                       // 嵌入模型（1536 维，与 pgvector 兼容）
        private int maxTokens = 4096;                                     // 单次最大输出 token
        private double temperature = 0.1;                                 // 默认 temperature（低值确保稳定性）
    }

    /** Claude Provider 配置（通过 Spring AI Anthropic 接入） */
    @Data
    public static class ClaudeConfig {
        private boolean enabled = true;              // 是否启用
        private String model = "claude-opus-4-6";   // 使用的 Claude 模型版本
        private int maxTokens = 4096;
        private double temperature = 0.1;
    }

    /** OpenAI Provider 配置（默认关闭，备用保底方案） */
    @Data
    public static class OpenAIConfig {
        private boolean enabled = false;                              // 默认关闭（按需开启）
        private String model = "gpt-4o";
        private String embeddingModel = "text-embedding-3-small";    // 1536 维嵌入模型
        private int maxTokens = 4096;
    }
}

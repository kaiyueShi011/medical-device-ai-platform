package com.medops.api.config;

import com.medops.api.websocket.AgentStreamHandler;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

/**
 * WebSocket 配置，注册 Agent 执行过程的实时推流端点。
 * 客户端通过 /ws/agent/{sessionId} 建立 WebSocket 连接后，
 * 可接收 Agent 执行步骤、思考过程和最终结论的实时流式输出。
 */
@Configuration
@EnableWebSocket
@RequiredArgsConstructor
public class WebSocketConfig implements WebSocketConfigurer {

    private final AgentStreamHandler agentStreamHandler;

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        // setAllowedOrigins("*") 允许所有跨域来源，生产环境应限制为具体域名
        registry.addHandler(agentStreamHandler, "/ws/agent/{sessionId}")
                .setAllowedOrigins("*");
    }
}

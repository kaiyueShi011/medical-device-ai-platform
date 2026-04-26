package com.medops.api.websocket;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.medops.common.enums.AgentState;
import com.medops.common.event.AgentStateChangedEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * AgentStreamHandler —— Agent 运行状态的 WebSocket 实时推送处理器。
 *
 * <p>前端建立 WebSocket 连接到 /ws/agent/{sessionId} 后，
 * 可实时接收 Agent 状态变更（如 THINKING → TOOL_CALLING → COMPLETED）推送，
 * 无需轮询 REST 接口。
 *
 * <p>连接管理采用 ConcurrentHashMap 存储 agentSessionId → WebSocketSession 映射，
 * 因为连接建立/断开和消息推送可能来自不同线程（HTTP 升级线程 vs Spring 事件发布线程）。
 * Agent 会话 ID 从 URL 路径末段提取（/ws/agent/{sessionId}），与 HTTP API 的 sessionId 保持一致，
 * 确保同一个 Agent 任务的 REST 调用和 WebSocket 推送使用相同的会话标识。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AgentStreamHandler extends TextWebSocketHandler {

    private final ObjectMapper objectMapper;
    /**
     * 活跃 WebSocket 连接映射：agentSessionId -> WebSocketSession。
     * 使用 ConcurrentHashMap 而非 HashMap，因为连接注册（HTTP 线程）和
     * 消息推送（Spring 事件线程）并发发生。
     */
    private final Map<String, WebSocketSession> activeSessions = new ConcurrentHashMap<>();

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        String agentSessionId = extractSessionId(session);
        if (agentSessionId != null) {
            activeSessions.put(agentSessionId, session);
            log.info("WebSocket connected for agent session: {}", agentSessionId);
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        String agentSessionId = extractSessionId(session);
        if (agentSessionId != null) {
            activeSessions.remove(agentSessionId);
        }
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        // 客户端可发送保活 ping；当前仅记录日志，未来可扩展为双向指令通道
        log.debug("WebSocket message from {}: {}", session.getId(), message.getPayload());
    }

    /**
     * 向指定 Agent 会话的 WebSocket 客户端推送状态更新。
     * 若客户端已断开（wsSession == null 或 !isOpen），静默忽略——
     * 前端刷新后可通过 REST 接口重新查询最终状态。
     */
    public void pushStateUpdate(String agentSessionId, AgentState state, String message) {
        WebSocketSession wsSession = activeSessions.get(agentSessionId);
        if (wsSession != null && wsSession.isOpen()) {
            try {
                String payload = objectMapper.writeValueAsString(Map.of(
                        "type", "STATE_UPDATE",
                        "sessionId", agentSessionId,
                        "state", state.name(),
                        "message", message != null ? message : ""
                ));
                wsSession.sendMessage(new TextMessage(payload));
            } catch (IOException e) {
                log.warn("Failed to push WS update to session {}: {}", agentSessionId, e.getMessage());
            }
        }
    }

    /**
     * 监听 Spring 应用内部的 AgentStateChangedEvent，桥接到 WebSocket 推送。
     * 使用 Spring 事件机制而非直接调用，是为了解耦 Agent 执行核心与 WebSocket 基础设施：
     * Agent 只发布事件，不感知 WebSocket 是否存在。
     */
    @EventListener
    public void onStateChanged(AgentStateChangedEvent event) {
        pushStateUpdate(event.sessionId(), event.state(), event.message());
    }

    /**
     * 从 WebSocket URL 路径中解析 agentSessionId。
     * 路径格式约定：/ws/agent/{sessionId}，末段即为会话 ID。
     */
    private String extractSessionId(WebSocketSession session) {
        String path = session.getUri() != null ? session.getUri().getPath() : null;
        if (path != null && path.contains("/ws/agent/")) {
            return path.substring(path.lastIndexOf('/') + 1);
        }
        return null;
    }
}

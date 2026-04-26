package com.medops.common.event;

import com.medops.common.enums.AgentState;

/**
 * Agent 状态变更事件，通过 Spring 事件机制解耦 AgentOrchestrator 与 WebSocket 推送层。
 */
public record AgentStateChangedEvent(String sessionId, AgentState state, String message) {}

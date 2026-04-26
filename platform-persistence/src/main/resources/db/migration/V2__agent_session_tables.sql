-- Agent session (FSM state persistence)
CREATE TABLE agent_session (
    id              VARCHAR(64) PRIMARY KEY,
    trace_id        VARCHAR(64) NOT NULL,
    user_id         VARCHAR(128),
    device_id       VARCHAR(64),
    alert_id        VARCHAR(64),
    state           VARCHAR(32) NOT NULL DEFAULT 'IDLE',
    user_message    TEXT,
    conclusion      TEXT,
    citations       JSONB,
    error_message   TEXT,
    created_at      TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    completed_at    TIMESTAMP WITH TIME ZONE
);

CREATE INDEX idx_session_trace ON agent_session(trace_id);
CREATE INDEX idx_session_user ON agent_session(user_id);
CREATE INDEX idx_session_state ON agent_session(state);
CREATE INDEX idx_session_created ON agent_session(created_at DESC);

-- Agent plan steps
CREATE TABLE agent_plan_step (
    id              VARCHAR(64) PRIMARY KEY,
    session_id      VARCHAR(64) NOT NULL REFERENCES agent_session(id),
    step_no         INT NOT NULL,
    tool_name       VARCHAR(128) NOT NULL,
    params          JSONB,
    risk_level      VARCHAR(32) NOT NULL DEFAULT 'NONE',
    requires_approval BOOLEAN NOT NULL DEFAULT FALSE,
    status          VARCHAR(32) NOT NULL DEFAULT 'PENDING',
    result          JSONB,
    error_message   TEXT,
    started_at      TIMESTAMP WITH TIME ZONE,
    completed_at    TIMESTAMP WITH TIME ZONE
);

CREATE INDEX idx_plan_step_session ON agent_plan_step(session_id);

-- Tool execution log
CREATE TABLE tool_execution_log (
    id              BIGSERIAL PRIMARY KEY,
    session_id      VARCHAR(64),
    trace_id        VARCHAR(64),
    tool_name       VARCHAR(128) NOT NULL,
    params          JSONB,
    result          JSONB,
    success         BOOLEAN NOT NULL,
    error_message   TEXT,
    duration_ms     BIGINT,
    executed_by     VARCHAR(128),
    executed_at     TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_tool_log_session ON tool_execution_log(session_id);
CREATE INDEX idx_tool_log_tool ON tool_execution_log(tool_name);
CREATE INDEX idx_tool_log_executed ON tool_execution_log(executed_at DESC);

-- Approval tasks
CREATE TABLE approval_task (
    id              VARCHAR(64) PRIMARY KEY,
    session_id      VARCHAR(64) NOT NULL REFERENCES agent_session(id),
    step_id         VARCHAR(64) REFERENCES agent_plan_step(id),
    tool_name       VARCHAR(128) NOT NULL,
    params          JSONB,
    risk_level      VARCHAR(32) NOT NULL,
    status          VARCHAR(32) NOT NULL DEFAULT 'PENDING',
    requester       VARCHAR(128),
    approver        VARCHAR(128),
    reject_reason   TEXT,
    expires_at      TIMESTAMP WITH TIME ZONE,
    created_at      TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    decided_at      TIMESTAMP WITH TIME ZONE
);

CREATE INDEX idx_approval_session ON approval_task(session_id);
CREATE INDEX idx_approval_status ON approval_task(status);

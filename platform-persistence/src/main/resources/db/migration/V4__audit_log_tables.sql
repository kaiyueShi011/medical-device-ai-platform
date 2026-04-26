-- Long-term memory
CREATE TABLE long_term_memory (
    id              VARCHAR(64) PRIMARY KEY DEFAULT uuid_generate_v4()::text,
    device_id       VARCHAR(64),
    fault_type      VARCHAR(128),
    alert_type      VARCHAR(128),
    root_cause      TEXT,
    resolution      TEXT,
    session_id      VARCHAR(64),
    ticket_id       VARCHAR(64),
    tags            JSONB,
    embedding       vector(1536),
    created_at      TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_ltm_device ON long_term_memory(device_id);
CREATE INDEX idx_ltm_fault ON long_term_memory(fault_type);
CREATE INDEX idx_ltm_embedding ON long_term_memory
    USING ivfflat (embedding vector_cosine_ops)
    WITH (lists = 50);

-- Audit log (INSERT ONLY - protected by rules)
CREATE TABLE audit_log (
    id              BIGSERIAL,
    actor           VARCHAR(128) NOT NULL,
    action          VARCHAR(128) NOT NULL,
    tool_name       VARCHAR(128),
    resource_type   VARCHAR(64),
    resource_id     VARCHAR(64),
    params          JSONB,
    result          JSONB,
    evidence        JSONB,
    trace_id        VARCHAR(64),
    session_id      VARCHAR(64),
    ip_address      VARCHAR(64),
    created_at      TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    PRIMARY KEY (id, created_at)
) PARTITION BY RANGE (created_at);

-- Monthly partition for current month
CREATE TABLE audit_log_2026_01 PARTITION OF audit_log
    FOR VALUES FROM ('2026-01-01') TO ('2026-02-01');
CREATE TABLE audit_log_2026_02 PARTITION OF audit_log
    FOR VALUES FROM ('2026-02-01') TO ('2026-03-01');
CREATE TABLE audit_log_2026_03 PARTITION OF audit_log
    FOR VALUES FROM ('2026-03-01') TO ('2026-04-01');
CREATE TABLE audit_log_2026_04 PARTITION OF audit_log
    FOR VALUES FROM ('2026-04-01') TO ('2026-05-01');
CREATE TABLE audit_log_2026_05 PARTITION OF audit_log
    FOR VALUES FROM ('2026-05-01') TO ('2026-06-01');
CREATE TABLE audit_log_2026_06 PARTITION OF audit_log
    FOR VALUES FROM ('2026-06-01') TO ('2026-07-01');
CREATE TABLE audit_log_2026_07 PARTITION OF audit_log
    FOR VALUES FROM ('2026-07-01') TO ('2026-08-01');
CREATE TABLE audit_log_2026_08 PARTITION OF audit_log
    FOR VALUES FROM ('2026-08-01') TO ('2026-09-01');
CREATE TABLE audit_log_2026_09 PARTITION OF audit_log
    FOR VALUES FROM ('2026-09-01') TO ('2026-10-01');
CREATE TABLE audit_log_2026_10 PARTITION OF audit_log
    FOR VALUES FROM ('2026-10-01') TO ('2026-11-01');
CREATE TABLE audit_log_2026_11 PARTITION OF audit_log
    FOR VALUES FROM ('2026-11-01') TO ('2026-12-01');
CREATE TABLE audit_log_2026_12 PARTITION OF audit_log
    FOR VALUES FROM ('2026-12-01') TO ('2027-01-01');

-- Protect audit log: rules prevent UPDATE and DELETE
CREATE RULE audit_log_no_update AS ON UPDATE TO audit_log DO INSTEAD NOTHING;
CREATE RULE audit_log_no_delete AS ON DELETE TO audit_log DO INSTEAD NOTHING;

CREATE INDEX idx_audit_actor ON audit_log(actor, created_at DESC);
CREATE INDEX idx_audit_trace ON audit_log(trace_id);
CREATE INDEX idx_audit_tool ON audit_log(tool_name);

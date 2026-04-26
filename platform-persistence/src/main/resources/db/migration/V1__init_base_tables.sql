-- Enable extensions
CREATE EXTENSION IF NOT EXISTS "uuid-ossp";

-- Device table
CREATE TABLE device (
    id          VARCHAR(64) PRIMARY KEY,
    site_id     VARCHAR(64) NOT NULL,
    name        VARCHAR(255) NOT NULL,
    model       VARCHAR(255),
    vendor      VARCHAR(255),
    status      VARCHAR(32) NOT NULL DEFAULT 'UNKNOWN',
    ip_address  VARCHAR(64),
    last_heartbeat TIMESTAMP WITH TIME ZONE,
    metadata    JSONB,
    created_at  TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at  TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_device_site ON device(site_id);
CREATE INDEX idx_device_status ON device(status);

-- Alert table
CREATE TABLE alert (
    id          VARCHAR(64) PRIMARY KEY DEFAULT uuid_generate_v4()::text,
    device_id   VARCHAR(64) NOT NULL REFERENCES device(id),
    alert_type  VARCHAR(128) NOT NULL,
    severity    VARCHAR(32) NOT NULL,
    title       VARCHAR(512) NOT NULL,
    description TEXT,
    status      VARCHAR(32) NOT NULL DEFAULT 'OPEN',
    occurred_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    resolved_at TIMESTAMP WITH TIME ZONE,
    metadata    JSONB,
    created_at  TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_alert_device ON alert(device_id);
CREATE INDEX idx_alert_status ON alert(status);
CREATE INDEX idx_alert_occurred ON alert(occurred_at DESC);

-- Ticket table
CREATE TABLE ticket (
    id          VARCHAR(64) PRIMARY KEY DEFAULT uuid_generate_v4()::text,
    alert_id    VARCHAR(64) REFERENCES alert(id),
    device_id   VARCHAR(64) REFERENCES device(id),
    title       VARCHAR(512) NOT NULL,
    description TEXT,
    status      VARCHAR(32) NOT NULL DEFAULT 'OPEN',
    priority    VARCHAR(32) NOT NULL DEFAULT 'MEDIUM',
    assignee    VARCHAR(128),
    sop_ref     VARCHAR(256),
    resolution  TEXT,
    created_by  VARCHAR(128),
    created_at  TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at  TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    closed_at   TIMESTAMP WITH TIME ZONE
);

CREATE INDEX idx_ticket_alert ON ticket(alert_id);
CREATE INDEX idx_ticket_device ON ticket(device_id);
CREATE INDEX idx_ticket_status ON ticket(status);

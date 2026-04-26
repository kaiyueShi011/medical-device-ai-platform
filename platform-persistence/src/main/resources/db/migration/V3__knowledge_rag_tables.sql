-- Enable pgvector
CREATE EXTENSION IF NOT EXISTS vector;

-- Knowledge document
CREATE TABLE knowledge_document (
    id          VARCHAR(64) PRIMARY KEY DEFAULT uuid_generate_v4()::text,
    title       VARCHAR(512) NOT NULL,
    doc_type    VARCHAR(64) NOT NULL,  -- SOP, FAQ, FAULT_CASE, DEVICE_MANUAL
    source_file VARCHAR(512),
    version     VARCHAR(32),
    status      VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    created_by  VARCHAR(128),
    created_at  TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_knowledge_doc_type ON knowledge_document(doc_type);

-- Knowledge chunks (with vector embedding)
CREATE TABLE knowledge_chunk (
    id              VARCHAR(64) PRIMARY KEY DEFAULT uuid_generate_v4()::text,
    doc_id          VARCHAR(64) NOT NULL REFERENCES knowledge_document(id) ON DELETE CASCADE,
    doc_title       VARCHAR(512) NOT NULL,
    doc_type        VARCHAR(64) NOT NULL,
    section         VARCHAR(256),
    chunk_index     INT NOT NULL,
    content         TEXT NOT NULL,
    embedding       vector(1536),
    token_count     INT,
    metadata        JSONB,
    created_at      TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_chunk_doc ON knowledge_chunk(doc_id);
CREATE INDEX idx_chunk_type ON knowledge_chunk(doc_type);
-- IVFFlat index for approximate nearest neighbor search
CREATE INDEX idx_chunk_embedding ON knowledge_chunk
    USING ivfflat (embedding vector_cosine_ops)
    WITH (lists = 100);

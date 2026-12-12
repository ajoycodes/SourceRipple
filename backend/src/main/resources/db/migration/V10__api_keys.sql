-- Project API keys for the read-only REST paths and the MCP endpoint. V9 dropped the first version of this
-- table, so it is created again here with the same shape.
CREATE TABLE api_keys (
    id           uuid         PRIMARY KEY,
    project_id   uuid         NOT NULL REFERENCES projects (id) ON DELETE CASCADE,
    name         varchar(100) NOT NULL,
    key_prefix   varchar(16)  NOT NULL,
    key_hash     varchar(64)  NOT NULL,
    scopes       jsonb        NOT NULL,
    created_by   uuid         NOT NULL REFERENCES users (id),
    created_at   timestamptz  NOT NULL,
    last_used_at timestamptz,
    revoked_at   timestamptz,
    CONSTRAINT uq_api_keys_key_hash UNIQUE (key_hash)
);

CREATE INDEX ix_api_keys_project ON api_keys (project_id, created_at);

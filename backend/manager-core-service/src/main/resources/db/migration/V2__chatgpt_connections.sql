-- "Sign in with ChatGPT" plan-usage connections. One row per ManagerOS account: a ChatGPT connection is never
-- shared between accounts. Tokens, the ID token and the email are encrypted at rest (AES-GCM, *_enc columns).
CREATE TABLE chatgpt_connections (
    id                  UUID PRIMARY KEY,
    owner_id            UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    ext_agent_host_id   VARCHAR(120) NOT NULL,
    client_id           VARCHAR(200),
    subject_enc         TEXT,
    email_enc           TEXT,
    id_token_enc        TEXT,
    access_token_enc    TEXT,
    refresh_token_enc   TEXT,
    access_expires_at   TIMESTAMPTZ,
    scopes              VARCHAR(500),
    model               VARCHAR(120),
    status              VARCHAR(30)  NOT NULL,
    connected_at        TIMESTAMPTZ,
    last_error_code     VARCHAR(60),
    last_error_at       TIMESTAMPTZ,
    created_at          TIMESTAMPTZ  NOT NULL,
    updated_at          TIMESTAMPTZ  NOT NULL,
    version             BIGINT       NOT NULL DEFAULT 0,
    CONSTRAINT uq_chatgpt_connections_owner UNIQUE (owner_id),
    CONSTRAINT ck_chatgpt_connections_status CHECK (status IN ('NOT_CONNECTED', 'CONNECTED', 'REAUTH_REQUIRED', 'PLAN_USAGE_DISABLED'))
);

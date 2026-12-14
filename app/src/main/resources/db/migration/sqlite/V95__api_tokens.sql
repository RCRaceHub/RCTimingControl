-- Tokens for outside tools calling /api/ext/v1 (#750). Only the SHA-256 hash of a token is stored; the prefix is its
-- first characters, kept so an admin can tell tokens apart. Scopes are a comma list of names (READ, SCREEN_MESSAGE,
-- AUDIO_ANNOUNCE). Times are UTC microseconds.
CREATE TABLE api_tokens (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    name VARCHAR(100) NOT NULL,
    token_hash VARCHAR(64) NOT NULL,
    token_prefix VARCHAR(12) NOT NULL,
    scopes VARCHAR(200) NOT NULL,
    created_by_user_id BIGINT,
    created_at BIGINT NOT NULL DEFAULT (CAST(unixepoch('subsec') * 1000000 AS INTEGER)),
    expires_at BIGINT,
    last_used_at BIGINT,
    revoked_at BIGINT,
    CONSTRAINT api_tokens_token_hash_key UNIQUE (token_hash)
);

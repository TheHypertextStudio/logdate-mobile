-- Track per-account bytes stored by third-party OAuth apps so LogDate can enforce
-- LOGDATE_EXTERNAL_CONTENT_MAX_BYTES without changing first-party journal storage.
CREATE TABLE IF NOT EXISTS oauth_external_content_usage (
    subject_did VARCHAR(255) PRIMARY KEY,
    bytes_used BIGINT NOT NULL DEFAULT 0,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

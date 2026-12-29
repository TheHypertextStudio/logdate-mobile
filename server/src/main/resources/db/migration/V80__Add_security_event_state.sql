-- Provider-agnostic identity provider security event deduplication,
-- provider identity sign-in holds, and account-level session revocation cutoffs.
CREATE TABLE IF NOT EXISTS security_event_dedup (
    provider_id VARCHAR(64) NOT NULL,
    jti VARCHAR(255) NOT NULL,
    event_types TEXT NOT NULL,
    received_at TIMESTAMPTZ NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (provider_id, jti)
);

CREATE INDEX IF NOT EXISTS idx_security_event_dedup_expires_at
    ON security_event_dedup (expires_at);

CREATE TABLE IF NOT EXISTS identity_provider_security_state (
    provider_id VARCHAR(64) NOT NULL,
    provider_subject VARCHAR(255) NOT NULL,
    signin_disabled BOOLEAN NOT NULL DEFAULT FALSE,
    disabled_reason VARCHAR(128),
    disabled_at TIMESTAMPTZ,
    updated_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (provider_id, provider_subject)
);

CREATE TABLE IF NOT EXISTS account_session_revocations (
    account_id UUID PRIMARY KEY REFERENCES accounts(id) ON DELETE CASCADE,
    revoked_before TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL
);

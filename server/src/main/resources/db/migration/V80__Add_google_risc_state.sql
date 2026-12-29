-- Google Cross-Account Protection (RISC) event deduplication, Google identity
-- disablement state, and account-level session revocation cutoffs.
CREATE TABLE IF NOT EXISTS google_risc_events (
    jti VARCHAR(255) PRIMARY KEY,
    event_types TEXT NOT NULL,
    received_at TIMESTAMPTZ NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_google_risc_events_expires_at
    ON google_risc_events (expires_at);

CREATE TABLE IF NOT EXISTS google_risc_identity_state (
    google_sub VARCHAR(255) PRIMARY KEY,
    google_signin_disabled BOOLEAN NOT NULL DEFAULT FALSE,
    disabled_reason VARCHAR(128),
    disabled_at TIMESTAMPTZ,
    updated_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE IF NOT EXISTS account_session_revocations (
    account_id UUID PRIMARY KEY REFERENCES accounts(id) ON DELETE CASCADE,
    revoked_before TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL
);

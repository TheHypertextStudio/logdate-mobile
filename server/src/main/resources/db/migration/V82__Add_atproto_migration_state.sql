-- Tracks ATProto PDS repository activation state separately from accounts.is_active
-- so outbound/inbound migration never interferes with traditional /api/v1 account auth.
CREATE TABLE atproto_migration_state (
    account_id UUID PRIMARY KEY REFERENCES accounts(id) ON DELETE CASCADE,
    activated BOOLEAN NOT NULL DEFAULT TRUE,
    deactivated_at TIMESTAMPTZ,
    delete_after TIMESTAMPTZ,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

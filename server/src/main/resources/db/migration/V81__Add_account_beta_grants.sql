-- Centralized account-level beta feature grants (e.g. atproto_plc_publication,
-- atproto_external_pds, atproto_spaces_v2). Grants are per-account and default off.
CREATE TABLE account_beta_grants (
    account_id UUID NOT NULL REFERENCES accounts(id) ON DELETE CASCADE,
    feature_key VARCHAR(64) NOT NULL,
    granted_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    granted_by VARCHAR(128),
    expires_at TIMESTAMPTZ,
    revoked_at TIMESTAMPTZ,
    PRIMARY KEY (account_id, feature_key),
    CONSTRAINT account_beta_grants_feature_key_format CHECK (feature_key ~ '^[a-z][a-z0-9_]{0,63}$')
);

CREATE INDEX idx_account_beta_grants_active_feature
    ON account_beta_grants (feature_key, account_id)
    WHERE revoked_at IS NULL;

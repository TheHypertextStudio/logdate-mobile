-- Store validated HTTPS client logo URIs on authorization requests, codes, and refresh tokens so
-- connected-app management can render app icons without refetching remote client metadata.
ALTER TABLE oauth_authorization_requests ADD COLUMN IF NOT EXISTS client_logo_uri TEXT NULL;
ALTER TABLE oauth_authorization_codes ADD COLUMN IF NOT EXISTS client_logo_uri TEXT NULL;
ALTER TABLE oauth_refresh_tokens ADD COLUMN IF NOT EXISTS client_logo_uri TEXT NULL;

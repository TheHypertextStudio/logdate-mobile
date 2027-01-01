-- Store client display names on authorization codes and refresh tokens so connected-app
-- management can display human-readable labels without refetching remote client metadata.
ALTER TABLE oauth_authorization_codes ADD COLUMN IF NOT EXISTS client_name VARCHAR(255) NULL;
ALTER TABLE oauth_refresh_tokens ADD COLUMN IF NOT EXISTS client_name VARCHAR(255) NULL;

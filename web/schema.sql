-- Additive website format and compatibility. Use explicit migrator only.
CREATE TABLE IF NOT EXISTS cm_site_users (
 id text PRIMARY KEY, name text NOT NULL, name_norm text NOT NULL UNIQUE,
 display_name text NOT NULL, email text NOT NULL DEFAULT '', email_norm text UNIQUE,
 password_hash text NOT NULL, role text NOT NULL DEFAULT 'player', enabled integer NOT NULL DEFAULT 1,
 email_verified integer NOT NULL DEFAULT 0, minecraft_uuid text NOT NULL DEFAULT '',
 minecraft_name text NOT NULL DEFAULT '', created_s bigint NOT NULL, updated_s bigint NOT NULL,
 last_login_s bigint NOT NULL DEFAULT 0, totp_secret text NOT NULL DEFAULT '',
 pending_totp text NOT NULL DEFAULT '', blocked_reason text NOT NULL DEFAULT '',
 blocked_until_s bigint NOT NULL DEFAULT 0, preferences text NOT NULL DEFAULT '{}'
);
CREATE TABLE IF NOT EXISTS cm_site_sessions (
 token_hash text PRIMARY KEY, user_id text NOT NULL REFERENCES cm_site_users(id),
 csrf text NOT NULL, created_s bigint NOT NULL, expires_s bigint NOT NULL, revoked_s bigint NOT NULL DEFAULT 0,
 reauth_s bigint NOT NULL DEFAULT 0, ip text NOT NULL DEFAULT '', user_agent text NOT NULL DEFAULT ''
);
CREATE TABLE IF NOT EXISTS cm_site_challenges (
 id text PRIMARY KEY, purpose text NOT NULL, email text NOT NULL, user_id text,
 code_hash text NOT NULL, payload text NOT NULL DEFAULT '{}', created_s bigint NOT NULL,
 expires_s bigint NOT NULL, consumed_s bigint NOT NULL DEFAULT 0, attempts integer NOT NULL DEFAULT 0
);
CREATE TABLE IF NOT EXISTS cm_site_mail_outbox (
 id text PRIMARY KEY, recipient text NOT NULL, subject text NOT NULL, body text NOT NULL,
 created_s bigint NOT NULL, expires_s bigint NOT NULL, sent_s bigint NOT NULL DEFAULT 0,
 attempts integer NOT NULL DEFAULT 0, next_attempt_s bigint NOT NULL DEFAULT 0,
 last_error text NOT NULL DEFAULT '', html text NOT NULL DEFAULT ''
);
CREATE TABLE IF NOT EXISTS cm_site_attempts (key text PRIMARY KEY,times text NOT NULL DEFAULT '[]');
CREATE TABLE IF NOT EXISTS cm_site_audit (
 id text PRIMARY KEY, actor_id text NOT NULL, actor_name text NOT NULL, action text NOT NULL,
 target text NOT NULL DEFAULT '', reason text NOT NULL DEFAULT '', details text NOT NULL DEFAULT '{}', created_s bigint NOT NULL
);
CREATE TABLE IF NOT EXISTS cm_site_settings (key text PRIMARY KEY,value text NOT NULL,updated_s bigint NOT NULL,actor text NOT NULL);
CREATE TABLE IF NOT EXISTS cm_site_backup_codes (
 id text PRIMARY KEY,user_id text NOT NULL REFERENCES cm_site_users(id),code_hash text NOT NULL,consumed_s bigint NOT NULL DEFAULT 0
);
CREATE TABLE IF NOT EXISTS cm_site_receipts (
 actor_id text NOT NULL,key text NOT NULL,operation text NOT NULL,fingerprint text NOT NULL,
 status text NOT NULL,result text NOT NULL DEFAULT '{}',created_s bigint NOT NULL, PRIMARY KEY(actor_id,key)
);
CREATE TABLE IF NOT EXISTS cm_web_black_links (
 id text PRIMARY KEY, site_id text NOT NULL REFERENCES cm_site_users(id), minecraft_uuid text NOT NULL,
 minecraft_name text NOT NULL, signature text NOT NULL, expires_s bigint NOT NULL, used_s bigint NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS cm_web_black_link_actor ON cm_web_black_links(site_id,expires_s);

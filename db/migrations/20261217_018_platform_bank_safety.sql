-- 018: platform bank safety, saved recipients and audit.
-- Additive and idempotent. Apply only to a verified copy first.
SET search_path TO copimine;

CREATE TABLE IF NOT EXISTS cmv4_bank_limits (
    owner_uuid TEXT PRIMARY KEY,
    currency TEXT NOT NULL DEFAULT 'AR',
    single_limit BIGINT NOT NULL DEFAULT 1000000000 CHECK (single_limit > 0),
    daily_limit BIGINT NOT NULL DEFAULT 5000000000 CHECK (daily_limit > 0),
    updated_at BIGINT NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS cmv4_saved_recipients (
    owner_uuid TEXT NOT NULL,
    recipient_uuid TEXT NOT NULL,
    recipient_name TEXT NOT NULL DEFAULT '',
    label TEXT NOT NULL DEFAULT '',
    created_at BIGINT NOT NULL DEFAULT 0,
    PRIMARY KEY (owner_uuid, recipient_uuid)
);

CREATE TABLE IF NOT EXISTS cmv4_bank_audit (
    id BIGSERIAL PRIMARY KEY,
    time BIGINT NOT NULL,
    actor TEXT NOT NULL DEFAULT '',
    action TEXT NOT NULL,
    account_id TEXT NOT NULL DEFAULT '',
    amount BIGINT NOT NULL DEFAULT 0,
    details TEXT NOT NULL DEFAULT ''
);

-- Legacy shared audit table used by the first-party Fabric economy adapter.
-- Keeping it here makes a fresh database self-contained instead of relying on
-- a table that only existed on the historical site installation.
CREATE TABLE IF NOT EXISTS audit (
    time BIGINT,
    actor TEXT,
    action TEXT,
    details TEXT,
    admin_only INTEGER
);

CREATE INDEX IF NOT EXISTS idx_cmv4_bank_audit_account_time
    ON cmv4_bank_audit (account_id, time DESC);
CREATE INDEX IF NOT EXISTS idx_cmv4_saved_recipients_owner
    ON cmv4_saved_recipients (owner_uuid);

INSERT INTO cmv4_schema_migrations(version, applied_at, component)
VALUES ('20261217_018_platform_bank_safety', EXTRACT(EPOCH FROM now())::bigint * 1000, 'platform')
ON CONFLICT (version) DO NOTHING;
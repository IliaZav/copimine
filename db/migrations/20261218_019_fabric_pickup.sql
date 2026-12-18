-- Physical AR receipts and Web -> Fabric delivery queue. Run after 018.
SET search_path TO copimine;
CREATE TABLE IF NOT EXISTS cmv4_ar_notes(
 serial text PRIMARY KEY, holder text NOT NULL, amount bigint NOT NULL CHECK(amount BETWEEN 1 AND 1000000),
 issued_at bigint NOT NULL, status text NOT NULL CHECK(status IN ('READY','PRINTED','SPENT'))
);
CREATE INDEX IF NOT EXISTS idx_ar_notes_ready ON cmv4_ar_notes(holder,issued_at) WHERE status='READY';
CREATE INDEX IF NOT EXISTS idx_ar_pickup ON artifact_pending_deliveries(player_uuid,created_at) WHERE status='PENDING';
-- All callers, including older website code, must respect an account freeze.
CREATE OR REPLACE FUNCTION copimine.guard_frozen_ar() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
 IF OLD.currency='AR' AND OLD.status='FROZEN' AND NEW.balance IS DISTINCT FROM OLD.balance THEN
   RAISE EXCEPTION 'Frozen AR account' USING ERRCODE='23514';
 END IF;
 RETURN NEW;
END $$;
CREATE OR REPLACE TRIGGER cm_guard_ar BEFORE UPDATE OF balance ON cmv4_bank_accounts
 FOR EACH ROW EXECUTE FUNCTION copimine.guard_frozen_ar();
DO $$
BEGIN
 IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname='copimine_fabric_bank') THEN
   GRANT USAGE ON SCHEMA copimine TO copimine_fabric_bank;
   GRANT SELECT ON cmv4_schema_migrations,cmv4_players,artifact_items_catalog TO copimine_fabric_bank;
   GRANT SELECT,INSERT,UPDATE(balance,status,version,updated_at) ON cmv4_bank_accounts TO copimine_fabric_bank;
   GRANT SELECT,INSERT ON cmv4_bank_ledger,cmv4_bank_transfers TO copimine_fabric_bank;
   GRANT SELECT,INSERT,UPDATE(status) ON cmv4_ar_notes TO copimine_fabric_bank;
   GRANT INSERT ON cmv4_bank_audit TO copimine_fabric_bank;
   GRANT USAGE ON SEQUENCE cmv4_bank_audit_id_seq TO copimine_fabric_bank;
   GRANT SELECT,UPDATE(status,updated_at) ON artifact_pending_deliveries,artifact_item_instances TO copimine_fabric_bank;
   GRANT SELECT,UPDATE(status,updated_at,delivery_mode) ON artifact_purchases TO copimine_fabric_bank;
 END IF;
END $$;
INSERT INTO cmv4_schema_migrations(version,applied_at,component)
 VALUES ('20261218_019_fabric_pickup',EXTRACT(EPOCH FROM now())::bigint*1000,'platform')
 ON CONFLICT(version) DO NOTHING;

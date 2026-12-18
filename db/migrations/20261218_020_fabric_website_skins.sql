-- Optional Fabric website bridge. The site web/worker already own cm_site_skins.
-- Only this existing restricted game role needs read access to these three cosmetic columns.
-- Do not run before the corresponding site schema has initialized.
BEGIN;
SET LOCAL search_path=copimine, public;
DO $$
BEGIN
 IF to_regclass('copimine.cm_site_skins') IS NULL OR NOT EXISTS (
   SELECT 1 FROM pg_roles WHERE rolname='copimine_fabric_bank'
 ) THEN
   RAISE EXCEPTION 'Existing site skins table and native game role are required';
 END IF;
 GRANT SELECT (player_uuid, texture, slim) ON copimine.cm_site_skins TO copimine_fabric_bank;
END $$;
INSERT INTO cmv4_schema_migrations(version,applied_at,component)
 VALUES('20261218_020_fabric_website_skins',EXTRACT(EPOCH FROM now())::bigint*1000,'platform')
 ON CONFLICT(version) DO NOTHING;
COMMIT;

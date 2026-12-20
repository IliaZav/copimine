SET search_path TO copimine;
CREATE TABLE IF NOT EXISTS cm_photo_projects (
 id char(32) PRIMARY KEY,
 owner_uuid uuid NOT NULL,
 title text NOT NULL CHECK (char_length(title) BETWEEN 1 AND 26),
 cols int NOT NULL CHECK (cols BETWEEN 1 AND 16),
 rows int NOT NULL CHECK (rows BETWEEN 1 AND 16),
 tiles text[] NOT NULL CHECK (cardinality(tiles)=cols*rows),
 fingerprint char(64) NOT NULL,
 created_s bigint NOT NULL,
 UNIQUE(owner_uuid, fingerprint)
);
CREATE INDEX IF NOT EXISTS photo_projects_gallery ON cm_photo_projects(owner_uuid,created_s DESC);

CREATE TABLE IF NOT EXISTS cm_photo_invites (
 project char(32) PRIMARY KEY REFERENCES cm_photo_projects(id) ON DELETE CASCADE,
 code_hash char(64) UNIQUE NOT NULL,
 expires_s bigint NOT NULL
);

-- Accepting a 24h invitation grants continued access to that work only.
-- A receipt never transfers ownership or consumes a slot in the recipient's quota.
CREATE TABLE IF NOT EXISTS cm_photo_receipts (
 recipient uuid NOT NULL,
 project char(32) NOT NULL REFERENCES cm_photo_projects(id) ON DELETE CASCADE,
 accepted_s bigint NOT NULL,
 PRIMARY KEY (recipient, project)
);
CREATE INDEX IF NOT EXISTS photo_receipts_order ON cm_photo_receipts(recipient,accepted_s DESC);

-- The game still checks its linked player on list, lookup AND pixel read.
-- All fragments must remain approved for an accepted work to be printable.
CREATE OR REPLACE VIEW cm_photo_received AS
 SELECT r.recipient,r.project,r.accepted_s
 FROM cm_photo_receipts r JOIN cm_photo_projects p ON p.id=r.project
 WHERE p.owner_uuid<>r.recipient AND cardinality(p.tiles)=(
   SELECT count(*) FROM cm_photo_maps m WHERE m.owner_uuid=p.owner_uuid
   AND m.id=ANY(p.tiles) AND m.status='APPROVED'
 );

CREATE OR REPLACE VIEW cm_photo_printable AS
 SELECT id,owner_uuid,title,status,pixels,updated_s FROM cm_photo_maps
 UNION ALL
 SELECT m.id,r.recipient AS owner_uuid,m.title,m.status,m.pixels,r.accepted_s AS updated_s
 FROM cm_photo_received r JOIN cm_photo_projects p ON p.id=r.project
 JOIN cm_photo_maps m ON m.owner_uuid=p.owner_uuid AND m.id=ANY(p.tiles);

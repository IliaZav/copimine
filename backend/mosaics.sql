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

from pathlib import Path
from psycopg import sql
from .core import Config
def migrate(cfg):
    with cfg.db() as db:
        db.execute("SELECT pg_advisory_xact_lock(7319001)")
        db.execute(sql.SQL("SET LOCAL search_path TO {}, pg_catalog").format(sql.Identifier(cfg.site_schema)))
        db.execute(Path(__file__).with_name("schema.sql").read_text())
        db.execute(sql.SQL("CREATE TABLE IF NOT EXISTS {} (player_uuid text PRIMARY KEY,texture bytea NOT NULL,slim integer NOT NULL DEFAULT 0,bytes bigint NOT NULL,sha256 text NOT NULL,uploaded_s bigint NOT NULL,updated_s bigint NOT NULL,actor_id text NOT NULL)").format(cfg.game("cm_site_skins")))
if __name__=="__main__":migrate(Config.from_env())

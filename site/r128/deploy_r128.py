#!/usr/bin/env python3
"""Atomic CAS release activation on prod for CopiMine R128 (Mod + DB grants schema).

Leaves active Launcher 2.0.23 and Voicechat 2.6.28 completely untouched.

Expected to run via:
  systemd-run --wait --pipe --collect -p EnvironmentFile=/etc/copimine-site.env \
    /opt/copimine-site/.venv/bin/python /tmp/r128-stage/deploy_r128.py [--dry-run]
"""
from __future__ import annotations

import hashlib
import json
import os
import shutil
import sys
import time
import uuid
from pathlib import Path

import psycopg

sys.path.insert(0, "/opt/copimine-site")

RELEASES_ROOT = Path(os.environ.get("COPIMINE_LAUNCHER_RELEASES_DIR", "/var/lib/copimine-site/launcher/releases"))
BLOCK_SIZE = 2 * 1024 * 1024

EXPECTED_ACTIVE = {
    "mod": ("9c61f63b52a14d3d", "5e82719c9b82877976dc83c055209b93cf5171baf3ca1b1ac40401c92bc3b1ed"),
    "launcher": ("0682fac2d2614af6", "91659dd4e4acdc89449ee874a90a50476d548353f580ff88243b01ce64e48739"),
    "voicechat": ("26f29169d08e408d936100d74be735c5", "544df9062b39cb77524712b53a39a6bf7e17f30991c8fd090c1e0758b52abda7"),
}

STAGED_MOD = Path("/tmp/r128-stage/CopiMine-R128-26.4.jar")
EXPECTED_MOD_SHA = "48b432357b0a493e11ee58beeaeb0f8d608aab3b9ff9f0e3a144dd85a5ae89ec"


def hash_and_blocks(path: Path) -> tuple[str, int, list[str]]:
    full = hashlib.sha256()
    blocks: list[str] = []
    size = 0
    with path.open("rb") as fh:
        while True:
            chunk = fh.read(BLOCK_SIZE)
            if not chunk:
                break
            full.update(chunk)
            blocks.append(hashlib.sha256(chunk).hexdigest())
            size += len(chunk)
    return full.hexdigest(), size, blocks


def main() -> None:
    dry_run = "--dry-run" in sys.argv
    mod_sha, mod_size, mod_blocks = hash_and_blocks(STAGED_MOD)
    assert mod_sha == EXPECTED_MOD_SHA, f"MOD SHA mismatch: {mod_sha} != {EXPECTED_MOD_SHA}"

    mod_dest = RELEASES_ROOT / "mod" / f"{mod_sha[:12]}-CopiMine-R128-26.4.jar"

    con = psycopg.connect(os.environ["DATABASE_URL"])
    try:
        with con.transaction():
            cur = con.cursor()
            cur.execute("LOCK TABLE cm_launcher_releases IN SHARE ROW EXCLUSIVE MODE")
            cur.execute("SELECT kind, id, sha256 FROM cm_launcher_releases WHERE is_active=1")
            active = {r[0]: (r[1], r[2]) for r in cur.fetchall()}
            for k, exp in EXPECTED_ACTIVE.items():
                if active.get(k) != exp:
                    raise SystemExit(f"CAS mismatch for {k}: live={active.get(k)} expected={exp}")
            print(f"CAS_CHECK_OK dry_run={dry_run} mod={mod_sha[:12]}({mod_size}B,{len(mod_blocks)}blk)")
            if dry_run:
                return

            # Ensure R128 admin item grants table exists in copimine schema
            cur.execute(
                """
                CREATE TABLE IF NOT EXISTS copimine.cm_admin_item_grants (
                    grant_id TEXT PRIMARY KEY,
                    player_uuid TEXT NOT NULL,
                    player_name TEXT NOT NULL DEFAULT '',
                    item_id TEXT NOT NULL,
                    item_name TEXT NOT NULL DEFAULT '',
                    quantity INTEGER NOT NULL DEFAULT 1,
                    delivery_mode TEXT NOT NULL DEFAULT 'LAVKA',
                    status TEXT NOT NULL DEFAULT 'PENDING',
                    actor TEXT NOT NULL DEFAULT 'admin',
                    reason TEXT NOT NULL DEFAULT '',
                    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
                    delivered_at TIMESTAMPTZ
                )
                """
            )
            cur.execute(
                """
                CREATE INDEX IF NOT EXISTS idx_cm_admin_item_grants_player
                    ON copimine.cm_admin_item_grants (player_uuid, status, delivery_mode)
                """
            )

            mod_dest.parent.mkdir(parents=True, exist_ok=True)
            shutil.copy2(STAGED_MOD, mod_dest)
            os.chmod(mod_dest, 0o644)
            try:
                import pwd, grp
                uid = pwd.getpwnam("copimine-site").pw_uid
                gid = grp.getgrnam("copimine").gr_gid
                os.chown(mod_dest, uid, gid)
            except Exception:
                pass

            now_s = int(time.time())
            mod_id = uuid.uuid4().hex[:16]

            cur.execute("UPDATE cm_launcher_releases SET is_active=0 WHERE kind='mod' AND is_active=1")
            cur.execute(
                """
                INSERT INTO cm_launcher_releases
                (id, kind, version, mc_version, loader_version, filename, storage_path, sha256, size_bytes,
                 changelog, is_active, uploaded_by, created_s, pack_version, java_min, min_launcher_version,
                 block_size, block_hashes_json, meta_json)
                VALUES (%s,'mod','0.15.2-rift-R128','26.4','0.20.1','CopiMine-R128-26.4.jar',%s,%s,%s,%s,1,'release-bot',%s,'',25,'2.0.23',%s,%s,'{}')
                """,
                (
                    mod_id,
                    str(mod_dest),
                    mod_sha,
                    mod_size,
                    "CopiMine R128: 3D-чертёж антигрифа в стиле Litematica (гибридный рендер блоков + авто-детектор всплеска разрушений + выбор момента отката + меню зоны), обновлённая пиксель-арт Лавка (прямая покупка за AR и CM + единая выдача заказов и подарков админки) и Банк, живой Zero-Load мост координат и инвентарей для веб-админки.",
                    now_s,
                    BLOCK_SIZE,
                    json.dumps(mod_blocks, separators=(",", ":")),
                ),
            )
            print(f"DB_ACTIVATED mod_id={mod_id}")
    finally:
        con.close()

    if not dry_run:
        from backend.db import Database
        from backend.config import Settings
        from backend import launcher as mod_launcher, torrent as mod_torrent
        db = Database(Settings.from_env().database_url)
        z = mod_launcher.rebuild_active_mod_zip(db)
        print("MODPACK_REBUILT:", z)
        active = mod_launcher.get_active_releases(db)
        for kind in ("mod", "launcher", "voicechat"):
            row = active.get(kind)
            if row:
                out = {}
                mod_torrent.enrich_manifest_release(dict(row), out)
                print(f"TORRENT_READY {kind}:", out.get("torrentUrl", ""))


if __name__ == "__main__":
    main()

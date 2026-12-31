#!/usr/bin/env python3
"""Atomic CAS release activation on prod for CopiMine R130 (Mod R130 + Launcher v2.0.24 + pre-R124 crash triage).

Leaves active Voicechat 2.6.28 completely untouched.

Expected to run via:
  systemd-run --wait --pipe --collect -p EnvironmentFile=/etc/copimine-site.env \
    /opt/copimine-site/.venv/bin/python /tmp/r130-stage/deploy_r130.py [--dry-run]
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
    "mod": ("414df42c17cf42d5", "cdd186db336aa7a0ee23e701fcff91fb469ed84704d8404f4619a4a3aa2f5c00"),
    "launcher": ("0682fac2d2614af6", "91659dd4e4acdc89449ee874a90a50476d548353f580ff88243b01ce64e48739"),
    "voicechat": ("26f29169d08e408d936100d74be735c5", "544df9062b39cb77524712b53a39a6bf7e17f30991c8fd090c1e0758b52abda7"),
}

STAGED_MOD = Path("/tmp/r130-stage/CopiMine-R130-26.4.jar")
EXPECTED_MOD_SHA = "ae81e450372fa22d838ef2a56521a551df09f8c5649403acb6288c8fac2ab770"

STAGED_LAUNCHER = Path("/tmp/r130-stage/CopimineLauncher-2.0.25.exe")
EXPECTED_LAUNCHER_SHA = "de6e4230e127b6f41e4d7b32a91842b076df0ab54864f3d6e562d7c9f7c7d9ea"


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


def chown_site(path: Path) -> None:
    os.chmod(path, 0o644)
    try:
        import pwd, grp
        uid = pwd.getpwnam("copimine-site").pw_uid
        gid = grp.getgrnam("copimine").gr_gid
        os.chown(path, uid, gid)
    except Exception:
        pass


def main() -> None:
    dry_run = "--dry-run" in sys.argv
    mod_sha, mod_size, mod_blocks = hash_and_blocks(STAGED_MOD)
    assert mod_sha == EXPECTED_MOD_SHA, f"MOD SHA mismatch: {mod_sha} != {EXPECTED_MOD_SHA}"

    lnch_sha, lnch_size, lnch_blocks = hash_and_blocks(STAGED_LAUNCHER)
    assert lnch_sha == EXPECTED_LAUNCHER_SHA, f"LAUNCHER SHA mismatch: {lnch_sha} != {EXPECTED_LAUNCHER_SHA}"

    mod_dest = RELEASES_ROOT / "mod" / f"{mod_sha[:12]}-CopiMine-R130-26.4.jar"
    lnch_dest = RELEASES_ROOT / "launcher" / f"{lnch_sha[:12]}-CopimineLauncher-2.0.25.exe"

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

            cur.execute(
                """
                SELECT COUNT(*) FROM cm_launcher_crashes
                WHERE status IN ('new', 'investigating')
                  AND COALESCE(mod_version, '') NOT LIKE '%R124%'
                  AND COALESCE(mod_version, '') NOT LIKE '%R125%'
                  AND COALESCE(mod_version, '') NOT LIKE '%R126%'
                  AND COALESCE(mod_version, '') NOT LIKE '%R127%'
                  AND COALESCE(mod_version, '') NOT LIKE '%R128%'
                  AND COALESCE(mod_version, '') NOT LIKE '%R129%'
                  AND COALESCE(mod_version, '') NOT LIKE '%R130%'
                """
            )
            obsolete_crashes = int(cur.fetchone()[0])

            print(
                f"CAS_CHECK_OK dry_run={dry_run} "
                f"mod={mod_sha[:12]}({mod_size}B,{len(mod_blocks)}blk) "
                f"launcher={lnch_sha[:12]}({lnch_size}B,{len(lnch_blocks)}blk) "
                f"obsolete_crashes_to_close={obsolete_crashes}"
            )
            if dry_run:
                return

            mod_dest.parent.mkdir(parents=True, exist_ok=True)
            lnch_dest.parent.mkdir(parents=True, exist_ok=True)
            shutil.copy2(STAGED_MOD, mod_dest)
            chown_site(mod_dest)
            shutil.copy2(STAGED_LAUNCHER, lnch_dest)
            chown_site(lnch_dest)

            now_s = int(time.time())
            mod_id = uuid.uuid4().hex[:16]
            lnch_id = uuid.uuid4().hex[:16]

            cur.execute("UPDATE cm_launcher_releases SET is_active=0 WHERE kind IN ('mod', 'launcher') AND is_active=1")
            cur.execute(
                """
                INSERT INTO cm_launcher_releases
                (id, kind, version, mc_version, loader_version, filename, storage_path, sha256, size_bytes,
                 changelog, is_active, uploaded_by, created_s, pack_version, java_min, min_launcher_version,
                 block_size, block_hashes_json, meta_json)
                VALUES (%s,'mod','0.15.2-rift-R130','26.4','0.20.1','CopiMine-R130-26.4.jar',%s,%s,%s,%s,1,'release-bot',%s,'',25,'2.0.25',%s,%s,'{}')
                """,
                (
                    mod_id,
                    str(mod_dest),
                    mod_sha,
                    mod_size,
                    "CopiMine R130: мост совместимости GrimAC 2.3.76 с эликсирами и артефактами (0 ложных киков на блинке Слезы пустоты, дальности Гириона, шаге Феты/Чупса, стойкости СОС, воде Колы и Крыльях ангела) + мгновенная трансляция реальных флагов GrimAC в админку; лайв-редактирование слотов инвентаря и эндер-сундука с сайта; глобальный детокс онлайн в /admin и на сайте; центр живых алертов.",
                    now_s,
                    BLOCK_SIZE,
                    json.dumps(mod_blocks, separators=(",", ":")),
                ),
            )
            cur.execute(
                """
                INSERT INTO cm_launcher_releases
                (id, kind, version, mc_version, loader_version, filename, storage_path, sha256, size_bytes,
                 changelog, is_active, uploaded_by, created_s, pack_version, java_min, min_launcher_version,
                 block_size, block_hashes_json, meta_json)
                VALUES (%s,'launcher','2.0.25','26.4','0.20.1','CopimineLauncher-2.0.25.exe',%s,%s,%s,%s,1,'release-bot',%s,'',25,'2.0.25',%s,%s,'{}')
                """,
                (
                    lnch_id,
                    str(lnch_dest),
                    lnch_sha,
                    lnch_size,
                    "CopiMine Launcher v2.0.24: защита от динамического подключения JVM-агентов и отладчиков (instrument.dll, jdwp.dll, attach.dll, .attach_pid) и периодическая проверка SHA-256 основных модов каждые 30 секунд во время игры.",
                    now_s,
                    BLOCK_SIZE,
                    json.dumps(lnch_blocks, separators=(",", ":")),
                ),
            )

            # Triage and close obsolete pre-R124 open crashes
            cur.execute(
                """
                UPDATE cm_launcher_crashes
                SET status='fixed'
                WHERE status IN ('new', 'investigating')
                  AND COALESCE(mod_version, '') NOT LIKE '%R124%'
                  AND COALESCE(mod_version, '') NOT LIKE '%R125%'
                  AND COALESCE(mod_version, '') NOT LIKE '%R126%'
                  AND COALESCE(mod_version, '') NOT LIKE '%R127%'
                  AND COALESCE(mod_version, '') NOT LIKE '%R128%'
                  AND COALESCE(mod_version, '') NOT LIKE '%R129%'
                  AND COALESCE(mod_version, '') NOT LIKE '%R130%'
                """
            )
            closed_cnt = cur.rowcount
            print(f"DB_ACTIVATED mod_id={mod_id} launcher_id={lnch_id} closed_obsolete_crashes={closed_cnt}")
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

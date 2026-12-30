"""Direct Fabric BlueMap publisher (R125).

Publishes dual-scope BlueMap snapshots from the live Fabric 26.4 BlueMap webroot
into immutable content-addressed storage at /var/lib/copimine-site/maps:
  - public scope (public_overworld/nether/end): ONLY chunks explored by players (min-inhabited-time >= 20)
  - private scope (admin_overworld/nether/end): FULL pre-generated world (min-inhabited-time = 0, flat lowres)

Designed to be run by copimine-map-publisher.timer (every 60s) or on-demand via --force,
eliminating the dead legacy Paper RPC map.health / unsupported_action loop.
"""
from __future__ import annotations

import argparse
import json
import logging
import os
import time
import uuid
from pathlib import Path

from .config import Settings
from .db import Database
from .maps import MapJobs, MapStorage, PublicationError

LOG = logging.getLogger("copimine.map_publisher")
DEFAULT_FABRIC_BLUEMAP_WEB = Path("/var/lib/copimine-fabric-test/server/bluemap/web")


def resolve_bluemap_source(settings: Settings) -> Path:
    env_path = os.getenv("BLUEMAP_WEB_ROOT", "").strip()
    if env_path:
        return Path(env_path)
    if DEFAULT_FABRIC_BLUEMAP_WEB.is_dir():
        return DEFAULT_FABRIC_BLUEMAP_WEB
    return settings.game_root / "minecraft" / "server" / "bluemap" / "web"


def fix_site_permissions(root: Path, user: str = "copimine-site", group: str = "copimine") -> None:
    if os.name == "nt" or os.geteuid() != 0:
        return
    import grp
    import pwd
    try:
        uid = pwd.getpwnam(user).pw_uid
        gid = grp.getgrnam(group).gr_gid
    except KeyError:
        return
    for current, dirs, files in os.walk(root):
        cp = Path(current)
        try:
            st = cp.stat()
            if st.st_uid != uid or st.st_gid != gid:
                os.chown(cp, uid, gid)
            if (st.st_mode & 0o777) != 0o2750:
                os.chmod(cp, 0o2750)
        except OSError:
            pass
        for fname in files:
            fp = cp / fname
            try:
                st = fp.lstat()
                if st.st_uid != uid or st.st_gid != gid:
                    os.chown(fp, uid, gid)
                want = 0o440 if cp.name == "blobs" else 0o640
                if (st.st_mode & 0o777) != want:
                    os.chmod(fp, want)
            except OSError:
                pass


def run_once(database: Database, settings: Settings, source: Path | None = None, force: bool = False) -> dict:
    jobs = MapJobs(database, settings)
    storage = MapStorage(settings.map_root, settings.map_minimum_free_bytes)
    src = Path(source) if source else resolve_bluemap_source(settings)
    now = int(time.time())

    # Check schedule first so autoRefresh creates a queued job when due
    jobs.schedule(now)

    with database.transaction() as db:
        row = db.execute(
            "SELECT * FROM cm_site_map_jobs "
            "WHERE status IN ('queued','waiting_for_resources','running','validating','publishing') "
            "ORDER BY created_s LIMIT 1"
        ).fetchone()

    if not row:
        if not force:
            return {"ok": True, "action": "idle"}
        actor = {"id": "publisher", "name": "Публикация карты (CLI)"}
        job, _dup = jobs.enqueue(actor, f"force:{uuid.uuid4().hex[:16]}", "Принудительная публикация BlueMap", now)
    else:
        job = dict(row)

    actor = {"id": job["actor_id"], "name": job["actor_name"]}
    try:
        published = storage.current()
        if published.get("version") == job["id"]:
            jobs.phase(job, "completed", result=published)
            return {"ok": True, "action": "already_published", "publication": published}

        if not (src / "settings.json").is_file():
            raise PublicationError("bluemap_unavailable")

        jobs.phase(job, "running", result={"source": str(src), "startedAt": now})
        publication = storage.publish(
            src,
            job["id"],
            on_phase=lambda ph: jobs.phase(job, ph, result={"source": str(src), "startedAt": now}),
        )
        storage.cleanup(keep=2)
        fix_site_permissions(settings.map_root)
        jobs.phase(job, "completed", result=publication)
        database.audit(actor, "map.published", job["id"], job["reason"], publication)
        LOG.info(
            "Published BlueMap snapshot version=%s files=%s scopeFiles=%s",
            publication["version"],
            publication["files"],
            publication.get("scopeFiles"),
        )
        return {"ok": True, "action": "published", "publication": publication}
    except (PublicationError, OSError, ValueError) as err:
        code = str(err) if isinstance(err, PublicationError) else "publication_failed"
        jobs.phase(job, "failed", code)
        database.audit(actor, "map.failed", job["id"], job["reason"], {"jobId": job["id"], "error": code})
        LOG.warning("Direct BlueMap publication failed job=%s code=%s", job["id"], code)
        return {"ok": False, "action": "failed", "error": code}


def main() -> int:
    parser = argparse.ArgumentParser(description="Publish Fabric BlueMap snapshots into copimine-site storage")
    parser.add_argument("--force", action="store_true", help="Force a new publication even if no job is queued")
    parser.add_argument("--source", default="", help="Override BlueMap web directory")
    args = parser.parse_args()

    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(name)s: %(message)s")
    settings = Settings.from_env()
    settings.map_root.mkdir(parents=True, exist_ok=True)

    lock_fd = None
    if os.name != "nt":
        import fcntl
        lock_fd = (settings.map_root / "publisher.lock").open("a")
        try:
            fcntl.flock(lock_fd, fcntl.LOCK_EX | fcntl.LOCK_NB)
        except BlockingIOError:
            LOG.info("Another map publisher run is already active; skipping.")
            return 0
    try:
        database = Database(settings.database_url)
        database.initialize()
        res = run_once(database, settings, source=Path(args.source) if args.source else None, force=args.force)
        print(json.dumps(res, ensure_ascii=False))
        return 0 if res.get("ok") else 1
    finally:
        if lock_fd is not None:
            lock_fd.close()


if __name__ == "__main__":
    raise SystemExit(main())

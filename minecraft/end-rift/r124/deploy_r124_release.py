"""Atomic CAS activation of CopiMine-R124-26.4.jar in cm_launcher_releases + modpack.zip rebuild.
Leaves launcher (2.0.20, febd33e09c8e4420) and voicechat (2.6.28, 26f29169d08e408d936100d74be735c5) UNTOUCHED.
"""
import argparse
import hashlib
import json
import os
import pathlib
import shutil
import sys
import time
import uuid
import zipfile

sys.path.insert(0, "/opt/copimine-site")
with open("/etc/copimine-site.env", encoding="utf-8") as _f:
    for _line in _f:
        _line = _line.strip()
        if _line and not _line.startswith("#") and "=" in _line:
            _k, _v = _line.split("=", 1)
            os.environ.setdefault(_k, _v.strip('"').strip("'"))

from backend.config import Settings
from backend.db import Database
from backend.launcher import get_active_releases, rebuild_active_mod_zip

OLD_MOD = ("584b76eeaf0143c7", "e343a857869464c24dd388db81bf14ba91697c88e7850848dc77cef6752e0527")
EXPECTED_LAUNCHER = ("febd33e09c8e4420", "4e4c1a5bd3a4f2d14ee85f4bfb932e0a8f399dadc5bba268857a3d79b53212c7")
EXPECTED_VOICE = ("26f29169d08e408d936100d74be735c5", "544df9062b39cb77524712b53a39a6bf7e17f30991c8fd090c1e0758b52abda7")
BLOCK_SIZE = 2 * 1024 * 1024


def sha256_and_blocks(path: pathlib.Path):
    h_full = hashlib.sha256()
    blocks = []
    total = 0
    with path.open("rb") as f:
        while True:
            chunk = f.read(BLOCK_SIZE)
            if not chunk:
                break
            total += len(chunk)
            h_full.update(chunk)
            blocks.append(hashlib.sha256(chunk).hexdigest())
    return h_full.hexdigest(), total, blocks


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("action", choices=["apply", "rollback"])
    ap.add_argument("--jar", required=True)
    ap.add_argument("--expected-sha", required=True)
    ap.add_argument("--version", default="0.15.2-rift-R124")
    ap.add_argument("--filename", default="CopiMine-R124-26.4.jar")
    args = ap.parse_args()

    db = Database(Settings.from_env().database_url)
    jar_src = pathlib.Path(args.jar)
    assert jar_src.is_file(), f"Missing jar {jar_src}"
    sha, size, blocks = sha256_and_blocks(jar_src)
    assert sha == args.expected_sha.lower(), f"SHA mismatch {sha} != {args.expected_sha}"

    releases_mod_dir = pathlib.Path("/var/lib/copimine-site/launcher/releases/mod")
    releases_mod_dir.mkdir(parents=True, exist_ok=True)
    storage_dest = releases_mod_dir / f"{sha[:12]}-{args.filename}"

    if args.action == "apply":
        if not storage_dest.is_file() or sha256_and_blocks(storage_dest)[0] != sha:
            tmp_dest = storage_dest.with_suffix(".tmp")
            shutil.copy2(jar_src, tmp_dest)
            os.chmod(tmp_dest, 0o644)
            os.replace(tmp_dest, storage_dest)
            try:
                import pwd, grp
                uid = pwd.getpwnam("copimine-site").pw_uid
                gid = grp.getgrnam("copimine").gr_gid
                os.chown(storage_dest, uid, gid)
            except Exception:
                pass

        new_id = uuid.uuid4().hex[:16]
        now_s = int(time.time())
        changelog = (
            "R124: Лайв-античит (Silent-Aim, MaceKill, Velocity/Anti-KB, Phase/VClip, InvMove, FastUse, "
            "периодическая реатестация каждые 3 мин, корреляция GrimAC и единый Risk Score) + "
            "обновлённая регистрация и автоактивация лаунчера 2.0.20."
        )
        with db.transaction() as cx:
            cx.execute("LOCK TABLE cm_launcher_releases IN SHARE ROW EXCLUSIVE MODE")
            active = cx.execute("SELECT id, kind, sha256 FROM cm_launcher_releases WHERE is_active=1 ORDER BY kind").fetchall()
            found = {r["kind"]: (r["id"], r["sha256"]) for r in active}
            assert found.get("launcher") == EXPECTED_LAUNCHER, f"Unexpected active launcher: {found.get('launcher')}"
            assert found.get("voicechat") == EXPECTED_VOICE, f"Unexpected active voicechat: {found.get('voicechat')}"
            assert found.get("mod") == OLD_MOD, f"Unexpected active mod: {found.get('mod')}"

            existing = cx.execute("SELECT id FROM cm_launcher_releases WHERE kind='mod' AND sha256=%s", (sha,)).fetchone()
            if existing:
                new_id = existing["id"]
                cx.execute("UPDATE cm_launcher_releases SET is_active=0 WHERE id=%s AND kind='mod' AND is_active=1", (OLD_MOD[0],))
                cx.execute("UPDATE cm_launcher_releases SET is_active=1, version=%s, filename=%s, storage_path=%s, block_size=%s, block_hashes_json=%s, min_launcher_version='2.0.20', java_min=25 WHERE id=%s",
                           (args.version, args.filename, str(storage_dest), BLOCK_SIZE, json.dumps(blocks), new_id))
            else:
                n = cx.execute("UPDATE cm_launcher_releases SET is_active=0 WHERE id=%s AND kind='mod' AND is_active=1", (OLD_MOD[0],)).rowcount
                assert n == 1
                cx.execute(
                    "INSERT INTO cm_launcher_releases("
                    "id,kind,version,mc_version,loader_version,filename,storage_path,sha256,size_bytes,"
                    "changelog,is_active,uploaded_by,created_s,pack_version,java_min,min_launcher_version,"
                    "block_size,block_hashes_json,meta_json"
                    ") VALUES(%s,'mod',%s,'26.4','0.20.1',%s,%s,%s,%s,%s,1,'copimine-deploy-r124',%s,'',25,'2.0.20',%s,%s,'{}')",
                    (new_id, args.version, args.filename, str(storage_dest), sha, size, changelog, now_s, BLOCK_SIZE, json.dumps(blocks)),
                )
            cx.execute(
                "INSERT INTO cm_site_audit(id,actor_id,actor_name,action,target,reason,details,created_s) VALUES(%s,'system','CopiMine R124 Deploy','launcher.release_activate','mod',%s,%s,%s)",
                (uuid.uuid4().hex, "R124 rollout", json.dumps({"before": OLD_MOD, "after": [new_id, sha]}), now_s),
            )

        pack = rebuild_active_mod_zip(db)
        assert pack and sha256_and_blocks(pathlib.Path(pack["path"]))[0] == pack["sha256"], "modpack rebuild failed"
        active_after = get_active_releases(db)
        assert active_after["mod"]["id"] == new_id and active_after["mod"]["sha256"] == sha
        assert active_after["launcher"]["id"] == EXPECTED_LAUNCHER[0]
        assert active_after["voicechat"]["id"] == EXPECTED_VOICE[0]
        with zipfile.ZipFile(pack["path"]) as z:
            mod_bytes = z.read("mods/" + active_after["mod"]["filename"])
            assert hashlib.sha256(mod_bytes).hexdigest() == sha, "modpack zip mod sha mismatch"
        print(json.dumps({
            "ok": True,
            "action": "apply",
            "modId": new_id,
            "version": args.version,
            "sha256": sha,
            "sizeBytes": size,
            "blocks": len(blocks),
            "storagePath": str(storage_dest),
            "modpackSha256": pack["sha256"],
        }, ensure_ascii=False))
    else:
        with db.transaction() as cx:
            cx.execute("LOCK TABLE cm_launcher_releases IN SHARE ROW EXCLUSIVE MODE")
            cx.execute("UPDATE cm_launcher_releases SET is_active=0 WHERE kind='mod' AND is_active=1")
            n = cx.execute("UPDATE cm_launcher_releases SET is_active=1 WHERE id=%s AND kind='mod'", (OLD_MOD[0],)).rowcount
            assert n == 1
        rebuild_active_mod_zip(db)
        print("ROLLBACK_R123_OK")


if __name__ == "__main__":
    main()

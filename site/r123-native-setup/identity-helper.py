#!/usr/bin/env python3
"""Narrow privileged helper for CopiMine site <-> Minecraft identity sync.

Reads strictly validated JSON from stdin. Zero shell interpolation. Never exposes hashes.
Operations:
  - inspect:      { "op": "inspect", "mcName": "...", "mcUuid": "..." }
  - set_password: { "op": "set_password", "mcName": "...", "passwordHash": "$SHA$<16hex>$<64hex>" }
  - register_nick:{ "op": "register_nick", "mcName": "...", "mcUuid": "...", "passwordHash": "$SHA$..." }
  - rename_nick:  { "op": "rename_nick", "oldName": "...", "oldUuid": "...", "newName": "...", "newUuid": "..." }
"""
from __future__ import annotations

import json
import os
import pwd
import grp
import re
import shutil
import sqlite3
import sys
import tempfile
import time
from pathlib import Path

SERVER_ROOT = Path("/var/lib/copimine-fabric-test/server")
AUTHME_DB = SERVER_ROOT / "config" / "copimine" / "authme.db"
WHITELIST_JSON = SERVER_ROOT / "whitelist.json"
PLAYERS_DIR = SERVER_ROOT / "CopiMine" / "players"
BACKUP_ROOT = Path("/opt/copimine-backups/player-renames")

MC_NAME_RE = re.compile(r"^[A-Za-z0-9_]{3,16}$")
UUID_RE = re.compile(r"^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$")
AUTHME_HASH_RE = re.compile(r"^\$SHA\$[0-9a-f]{16}\$[0-9a-f]{64}$")

GAME_UID = pwd.getpwnam("copimine-fabric-test").pw_uid
GAME_GID = grp.getgrnam("copimine-fabric-test").gr_gid


def fail(msg: str, code: str = "error", status: int = 400) -> None:
    print(json.dumps({"ok": False, "code": code, "message": msg, "status": status}, ensure_ascii=False))
    sys.exit(0)


def chown_game(p: Path, mode: int = 0o600) -> None:
    os.chown(p, GAME_UID, GAME_GID)
    os.chmod(p, mode)


def atomic_write_json(path: Path, data) -> None:
    fd, tmp_name = tempfile.mkstemp(prefix=".wl-", dir=str(path.parent))
    try:
        with os.fdopen(fd, "w", encoding="utf-8") as f:
            json.dump(data, f, ensure_ascii=False, indent=2)
            f.write("\n")
        chown_game(Path(tmp_name), 0o600)
        os.replace(tmp_name, path)
    finally:
        if os.path.exists(tmp_name):
            try:
                os.unlink(tmp_name)
            except OSError:
                pass


def load_whitelist() -> list[dict]:
    if not WHITELIST_JSON.is_file():
        return []
    raw = json.loads(WHITELIST_JSON.read_text(encoding="utf-8"))
    return raw if isinstance(raw, list) else []


def make_backup(tag: str, extra_files: list[Path] | None = None) -> Path:
    ts = time.strftime("%Y%m%d-%H%M%S", time.gmtime())
    safe_tag = re.sub(r"[^A-Za-z0-9_-]", "_", tag)[:64]
    bdir = BACKUP_ROOT / f"{ts}-{safe_tag}"
    bdir.mkdir(parents=True, exist_ok=True)
    for src in [AUTHME_DB, WHITELIST_JSON] + (extra_files or []):
        if src.is_file():
            if src == AUTHME_DB:
                before=sqlite3.connect(str(src),timeout=10);target=sqlite3.connect(str(bdir/src.name),timeout=10)
                try:before.backup(target)
                finally:target.close();before.close()
                os.chmod(bdir/src.name,0o600)
            else:shutil.copy2(src,bdir/src.name)
    return bdir


def op_inspect(req: dict) -> dict:
    name = str(req.get("mcName") or "").strip()
    if not name or not MC_NAME_RE.fullmatch(name):
        return {"ok": True, "authmeExists": False, "whitelisted": False}
    con = sqlite3.connect(str(AUTHME_DB), timeout=10)
    try:
        row = con.execute(
            "SELECT realname, lastlogin, regdate FROM authme WHERE lower(username)=lower(?)",
            (name,),
        ).fetchone()
    finally:
        con.close()
    wl = load_whitelist()
    wl_hit = any(str(e.get("name") or "").lower() == name.lower() for e in wl)
    return {
        "ok": True,
        "authmeExists": row is not None,
        "authmeRealname": row[0] if row else "",
        "authmeLastLogin": int(row[1] or 0) if row else 0,
        "whitelisted": wl_hit,
    }


def op_check_free(name: str, ignore_lower: str = "") -> None:
    low = name.lower()
    if ignore_lower and low == ignore_lower:
        return
    con = sqlite3.connect(str(AUTHME_DB), timeout=10)
    try:
        row = con.execute("SELECT realname FROM authme WHERE lower(username)=?", (low,)).fetchone()
    finally:
        con.close()
    if row is not None:
        fail("Этот ник уже занят в базе аутентификации сервера.", "nick_taken", 409)
    wl = load_whitelist()
    if any(str(e.get("name") or "").lower() == low for e in wl):
        fail("Этот ник уже есть в белом списке сервера.", "nick_taken", 409)


def op_set_password(req: dict) -> dict:
    name = str(req.get("mcName") or "").strip()
    pwh = str(req.get("passwordHash") or "").strip()
    if not MC_NAME_RE.fullmatch(name):
        fail("Некорректный ник Minecraft.", "invalid_nick", 400)
    if not AUTHME_HASH_RE.fullmatch(pwh):
        fail("Некорректный формат хеша пароля.", "invalid_hash", 400)
    make_backup(f"pw-{name}")
    now_ms = int(time.time() * 1000)
    con = sqlite3.connect(str(AUTHME_DB), timeout=10)
    try:
        row = con.execute("SELECT rowid FROM authme WHERE lower(username)=lower(?)", (name,)).fetchone()
        if row:
            cur = con.execute("UPDATE authme SET password=?, realname=?, isLogged=0, hasSession=0 WHERE rowid=?", (pwh, name, row[0]))
            if cur.rowcount != 1:
                raise RuntimeError(f"unexpected rowcount={cur.rowcount}")
            created = False
        else:
            con.execute(
                "INSERT INTO authme(username, realname, password, regdate, world, isLogged, hasSession) "
                "VALUES(?, ?, ?, ?, 'world', 0, 0)",
                (name.lower(), name, pwh, now_ms),
            )
            created = True
        con.commit()
    finally:
        con.close()
    chown_game(AUTHME_DB, 0o600)
    return {"ok": True, "created": created}


def op_register_nick(req: dict) -> dict:
    name = str(req.get("mcName") or "").strip()
    mc_uuid = str(req.get("mcUuid") or "").strip().lower()
    pwh = str(req.get("passwordHash") or "").strip()
    if not MC_NAME_RE.fullmatch(name):
        fail("Некорректный ник Minecraft.", "invalid_nick", 400)
    if not UUID_RE.fullmatch(mc_uuid):
        fail("Некорректный UUID.", "invalid_uuid", 400)
    if not AUTHME_HASH_RE.fullmatch(pwh):
        fail("Некорректный формат хеша пароля.", "invalid_hash", 400)
    op_check_free(name)
    bdir = make_backup(f"reg-{name}")
    now_ms = int(time.time() * 1000)
    # 1. Insert AuthMe row first (atomic rollback if whitelist write fails)
    con = sqlite3.connect(str(AUTHME_DB), timeout=10)
    try:
        con.execute(
            "INSERT INTO authme(username, realname, password, regdate, world, isLogged, hasSession) "
            "VALUES(?, ?, ?, ?, 'world', 0, 0)",
            (name.lower(), name, pwh, now_ms),
        )
        con.commit()
    except sqlite3.IntegrityError:
        fail("Этот ник уже занят в базе аутентификации сервера.", "nick_taken", 409)
    finally:
        con.close()
    try:
        wl = load_whitelist()
        wl.append({"uuid": mc_uuid, "name": name})
        atomic_write_json(WHITELIST_JSON, wl)
    except Exception:
        con = sqlite3.connect(str(AUTHME_DB), timeout=10)
        try:
            con.execute("DELETE FROM authme WHERE lower(username)=?", (name.lower(),))
            con.commit()
        finally:
            con.close()
        chown_game(AUTHME_DB, 0o600)
        fail("Не удалось обновить файл белого списка.", "whitelist_write_error", 500)
    chown_game(AUTHME_DB, 0o600)
    return {"ok": True, "backupDir": str(bdir), "whitelistReloadPending": True}


def op_rename_nick(req: dict) -> dict:
    old_name = str(req.get("oldName") or "").strip()
    old_uuid = str(req.get("oldUuid") or "").strip().lower()
    new_name = str(req.get("newName") or "").strip()
    new_uuid = str(req.get("newUuid") or "").strip().lower()
    if not (MC_NAME_RE.fullmatch(old_name) and MC_NAME_RE.fullmatch(new_name)):
        fail("Некорректный ник Minecraft.", "invalid_nick", 400)
    if not (UUID_RE.fullmatch(old_uuid) and UUID_RE.fullmatch(new_uuid)):
        fail("Некорректный UUID.", "invalid_uuid", 400)
    if old_name.lower() == new_name.lower():
        fail("Новый ник совпадает с текущим.", "same_nick", 400)

    op_check_free(new_name, ignore_lower=old_name.lower())

    moves = [
        (PLAYERS_DIR / "data" / f"{old_uuid}.dat", PLAYERS_DIR / "data" / f"{new_uuid}.dat"),
        (PLAYERS_DIR / "data" / f"{old_uuid}.dat_old", PLAYERS_DIR / "data" / f"{new_uuid}.dat_old"),
        (PLAYERS_DIR / "stats" / f"{old_uuid}.json", PLAYERS_DIR / "stats" / f"{new_uuid}.json"),
        (PLAYERS_DIR / "advancements" / f"{old_uuid}.json", PLAYERS_DIR / "advancements" / f"{new_uuid}.json"),
    ]
    for src, dst in moves:
        if dst.exists():
            fail(f"Файл назначения уже существует: {dst.name}", "target_exists", 409)

    existing_srcs = [s for s, _ in moves if s.is_file()]
    bdir = make_backup(f"ren-{old_name}-to-{new_name}", existing_srcs)

    # 1. Update authme.db preserving exact password hash, regdate, coordinates, email, totp!
    moved_files = []
    try:
        con = sqlite3.connect(str(AUTHME_DB), timeout=10)
        try:
            row = con.execute("SELECT rowid FROM authme WHERE lower(username)=lower(?)", (old_name,)).fetchone()
            if row:
                cur = con.execute(
                    "UPDATE authme SET username=?, realname=?, isLogged=0, hasSession=0 WHERE rowid=?",
                    (new_name.lower(), new_name, row[0]),
                )
                if cur.rowcount != 1:
                    raise RuntimeError(f"unexpected rowcount={cur.rowcount}")
                con.commit()
        finally:
            con.close()
        chown_game(AUTHME_DB, 0o600)

        # 2. Update whitelist.json (remove old, add new)
        wl = load_whitelist()
        new_wl = [
            e for e in wl
            if str(e.get("uuid") or "").lower() != old_uuid and str(e.get("name") or "").lower() != old_name.lower()
        ]
        new_wl.append({"uuid": new_uuid, "name": new_name})
        atomic_write_json(WHITELIST_JSON, new_wl)

        # 3. Move playerdata (.dat, .dat_old), stats, advancements
        for src, dst in moves:
            if src.is_file():
                dst.parent.mkdir(parents=True, exist_ok=True)
                os.replace(src, dst)
                chown_game(dst, 0o600)
                moved_files.append(dst.name)
    except Exception:
        # Roll back disk state cleanly from backup
        if (bdir / AUTHME_DB.name).is_file():
            shutil.copy2(bdir / AUTHME_DB.name, AUTHME_DB)
            chown_game(AUTHME_DB, 0o600)
        if (bdir / WHITELIST_JSON.name).is_file():
            shutil.copy2(bdir / WHITELIST_JSON.name, WHITELIST_JSON)
            chown_game(WHITELIST_JSON, 0o600)
        for src, dst in moves:
            if dst.is_file() and (bdir / src.name).is_file():
                try:
                    os.replace(dst, src)
                    chown_game(src, 0o600)
                except OSError:
                    pass
        fail("Не удалось перенести файлы игрока; прежнее состояние восстановлено.", "rename_io_error", 500)

    return {
        "ok": True,
        "backupDir": str(bdir),
        "movedFiles": moved_files,
        "whitelistReloadPending": True,
    }


def sync_available():
    p=SERVER_ROOT / "config/copimine/identity-whitelist-ready"
    return p.is_file() and time.time()-p.stat().st_mtime < 15


def sync_whitelist(revoked=None):
    import hashlib,uuid
    if not sync_available():return False
    cfg=SERVER_ROOT / "config/copimine"
    nonce=uuid.uuid4().hex; sha=hashlib.sha256(WHITELIST_JSON.read_bytes()).hexdigest()
    payload={"nonce":nonce,"sha256":sha}
    if revoked:payload["revokedUuid"]=revoked
    atomic_write_json(cfg / "identity-whitelist-reload.json",payload)
    until=time.monotonic()+7
    while time.monotonic()<until:
        try:
            ack=json.loads((cfg / "identity-whitelist-ack.json").read_text())
            if ack.get("nonce")==nonce and ack.get("sha256")==sha:return True
        except (OSError,ValueError):pass
        time.sleep(.15)
    return False


def op_pending(req):
    import hashlib,uuid,fcntl
    name=str(req.get("mcName") or ""); ident=str(req.get("mcUuid") or ""); pwh=str(req.get("passwordHash") or "");expected=str(req.get("expectedHash") or "");alternate=str(req.get("alternateHash") or "")
    op=req["op"]
    if not MC_NAME_RE.fullmatch(name) or ident!=str(uuid.UUID(bytes=hashlib.md5(("OfflinePlayer:"+name).encode()).digest(),version=3)) or not AUTHME_HASH_RE.fullmatch(pwh) or (op not in {"register_pending","ensure_pending"} and not AUTHME_HASH_RE.fullmatch(expected)) or any(x and not AUTHME_HASH_RE.fullmatch(x) for x in (expected,alternate)):
        fail("Некорректные данные игрового профиля.","invalid_identity",400)
    if not sync_available():fail("Синхронизация белого списка пока недоступна.","whitelist_unavailable",503)
    lock=SERVER_ROOT / "config/copimine/.identity-provision.lock"
    with lock.open("a") as f:
        fcntl.flock(f,fcntl.LOCK_EX)
        wl=load_whitelist(); matches=[e for e in wl if str(e.get("name","")).lower()==name.lower() or str(e.get("uuid","")).lower()==ident]
        if any(e.get("name")!=name or e.get("uuid")!=ident for e in matches):fail("Этот ник уже занят.","nick_taken",409)
        if op=="register_pending" and matches:fail("Этот ник уже занят.","nick_taken",409)
        make_backup("pending-identity")
        con=sqlite3.connect(str(AUTHME_DB),timeout=10)
        created=False
        try:
            con.execute("BEGIN IMMEDIATE")
            existing=con.execute("SELECT password FROM authme WHERE lower(username)=?",(name.lower(),)).fetchone()
            if op=="register_pending" or (op=="ensure_pending" and not existing):
                if existing or matches:fail("Этот ник уже занят.","nick_taken",409)
                if any((PLAYERS_DIR/folder/(ident+suffix)).is_file() for folder,suffix in (("data",".dat"),("data",".dat_old"),("stats",".json"),("advancements",".json"))):fail("У этого игрового профиля уже есть данные.","nick_taken",409)
                con.execute("INSERT INTO authme(username,realname,password,regdate,world,isLogged,hasSession) VALUES(?,?,?,?, 'world',0,0)",(name.lower(),name,pwh,int(time.time()*1000)));created=True
            else:
                candidates={expected} if op!="ensure_pending" else {expected,alternate,pwh}
                if not existing or existing[0] not in candidates or not existing[0]:fail("Игровые данные уже изменились.","identity_changed",409)
                expected=existing[0]
                con.execute("UPDATE authme SET password=?,isLogged=0,hasSession=0 WHERE lower(username)=? AND password=?",(pwh,name.lower(),expected))
            con.commit()
            try:
                new=[e for e in wl if e not in matches]
                if op!="revoke_pending":new.append({"uuid":ident,"name":name})
                atomic_write_json(WHITELIST_JSON,new)
                if not sync_whitelist(ident if op=="revoke_pending" else None):raise RuntimeError("no ack")
            except Exception:
                if created:con.execute("DELETE FROM authme WHERE lower(username)=? AND password=?",(name.lower(),pwh))
                else:con.execute("UPDATE authme SET password=? WHERE lower(username)=? AND password=?",(expected,name.lower(),pwh))
                con.commit()
                actual=load_whitelist(); restore=[e for e in actual if not(e.get("name")==name and e.get("uuid")==ident)]+matches
                atomic_write_json(WHITELIST_JSON,restore);sync_whitelist(ident if not matches else None)
                fail("Не удалось подтвердить обновление игрового сервера.","whitelist_reload_failed",503)
        finally:con.close()
        chown_game(AUTHME_DB,0o600)
        return {"ok":True,"whitelistReloadPending":False}


def op_complete_pending_password(req):
    import hashlib,uuid,fcntl
    name=str(req.get("mcName") or "");ident=str(req.get("mcUuid") or "");expected=str(req.get("expectedHash") or "");new=str(req.get("passwordHash") or "")
    if not MC_NAME_RE.fullmatch(name) or ident!=str(uuid.UUID(bytes=hashlib.md5(("OfflinePlayer:"+name).encode()).digest(),version=3)) or not AUTHME_HASH_RE.fullmatch(expected) or not AUTHME_HASH_RE.fullmatch(new) or expected==new:fail("Неверные данные игрового профиля.","invalid_identity",400)
    lock=SERVER_ROOT / "config/copimine/.identity-provision.lock"
    with lock.open("a") as f:
        fcntl.flock(f,fcntl.LOCK_EX)
        entries=[e for e in load_whitelist() if e.get("name","").lower()==name.lower() or e.get("uuid")==ident]
        if entries!=[{"name":name,"uuid":ident}]:fail("Игровой профиль изменился.","identity_changed",409)
        con=sqlite3.connect(str(AUTHME_DB),timeout=10)
        try:
            con.execute("BEGIN IMMEDIATE");row=con.execute("SELECT password FROM authme WHERE lower(username)=?",(name.lower(),)).fetchone()
            if not row or row[0] not in {expected,new}:fail("Игровой пароль уже изменён.","identity_changed",409)
            if row[0]!=new:
                # Backup before the CAS, no plaintext/hash output. A durable website PREPARED intent reconciles interruption.
                make_backup("native-setup")
                if con.execute("UPDATE authme SET password=?,hasSession=0 WHERE lower(username)=? AND password=?",(new,name.lower(),expected)).rowcount!=1:fail("Игровой пароль уже изменён.","identity_changed",409)
            con.commit()
        finally:con.close()
        chown_game(AUTHME_DB,0o600)
        return {"ok":True}


PREWHITELIST_APPROVALS = Path("/etc/copimine-prewhitelist-reservations.json")

def op_adopt_prewhitelisted(req):
    import hashlib,uuid,fcntl
    # Only explicit root-owned one-to-one approvals; never authorize this solely from an existing whitelist name.
    name=str(req.get("mcName") or "");ident=str(req.get("mcUuid") or "");site=str(req.get("siteId") or "");new=str(req.get("passwordHash") or "");expected=str(req.get("expectedHash") or "")
    try:
        approvals=json.loads(PREWHITELIST_APPROVALS.read_text());entry=approvals.get(site) or {}; allowed=entry.get("name")==name and entry.get("uuid")==ident
    except (OSError,ValueError,TypeError):allowed=False
    if not allowed or not MC_NAME_RE.fullmatch(name) or ident!=str(uuid.UUID(bytes=hashlib.md5(("OfflinePlayer:"+name).encode()).digest(),version=3)) or not AUTHME_HASH_RE.fullmatch(new) or (expected and not AUTHME_HASH_RE.fullmatch(expected)):
        fail("Ник не был предварительно разрешён для этого аккаунта.","reservation_not_approved",403)
    lock=SERVER_ROOT / "config/copimine/.identity-provision.lock"
    with lock.open("a") as f:
        fcntl.flock(f,fcntl.LOCK_EX)
        wl=load_whitelist();matches=[e for e in wl if str(e.get("name","")).lower()==name.lower() or str(e.get("uuid","")).lower()==ident]
        if matches!=[{"name":name,"uuid":ident}]:fail("Белый список изменился.","identity_changed",409)
        make_backup("approved-prewhitelist")
        con=sqlite3.connect(str(AUTHME_DB),timeout=10)
        try:
            con.execute("BEGIN IMMEDIATE");row=con.execute("SELECT password FROM authme WHERE lower(username)=?",(name.lower(),)).fetchone()
            if row:
                if row[0] not in {expected,new}:fail("Игровой пароль уже задан другим способом.","identity_changed",409)
                con.execute("UPDATE authme SET password=?,isLogged=0,hasSession=0 WHERE lower(username)=? AND password=?",(new,name.lower(),row[0]))
            else:
                if any((PLAYERS_DIR/folder/(ident+suffix)).is_file() for folder,suffix in (("data",".dat"),("data",".dat_old"),("stats",".json"),("advancements",".json"))):fail("У этого игрового профиля уже есть данные.","nick_taken",409)
                con.execute("INSERT INTO authme(username,realname,password,regdate,world,isLogged,hasSession) VALUES(?,?,?,?, 'world',0,0)",(name.lower(),name,new,int(time.time()*1000)))
            con.commit()
        finally:con.close()
        chown_game(AUTHME_DB,0o600)
        return {"ok":True,"whitelistReloadPending":False}


def main() -> None:
    try:
        raw = sys.stdin.read(65536)
        req = json.loads(raw or "{}")
    except Exception:
        fail("Неверный JSON-запрос.", "invalid_json", 400)
    op = str(req.get("op") or "")
    if op == "inspect":
        res = op_inspect(req)
    elif op == "set_password":
        res = op_set_password(req)
    elif op == "register_nick":
        res = op_register_nick(req)
    elif op == "complete_pending_password":
        res = op_complete_pending_password(req)
    elif op == "adopt_prewhitelisted":
        res = op_adopt_prewhitelisted(req)
    elif op in {"register_pending","refresh_pending","revoke_pending","ensure_pending"}:
        res = op_pending(req)
    elif op == "rename_nick":
        res = op_rename_nick(req)
    else:
        fail("Неизвестная операция.", "unknown_op", 400)
        return
    print(json.dumps(res, ensure_ascii=False))


if __name__ == "__main__":
    main()

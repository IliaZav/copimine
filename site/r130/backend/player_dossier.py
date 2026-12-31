"""Fast, RBAC-gated Admin Player Moderation Dossier API.

Unifies profile, launcher-vs-mod detection, per-player crash logs & mod errors,
live balances, movement/coordinates trail, inventory snapshots, commands,
joins/quits, server chat/log history (with secret/IP redaction), site/game
audit logs, login history, sessions, finance ledger, shop orders, and support
tickets into one fast searchable endpoint.
"""
from __future__ import annotations

import gzip
import json
import re
import time
import uuid
from pathlib import Path
from typing import Any

from fastapi import APIRouter, Request, Response

from .security import PERMISSIONS, RANK, current_user, fail, check_hierarchy
from .launcher_security import list_reports, read_report

router = APIRouter()

_LOG_CACHE: dict[str, Any] = {"at": 0.0, "entries": []}
_LOG_TTL_SECONDS = 25.0
_LOG_DIRS = (
    Path("/var/lib/copimine-fabric-test/server/logs"),
    Path("/opt/copimine-game/minecraft/server/logs"),
)

_SENSITIVE_CMD_RE = re.compile(
    r"^/?(?:l|login|log|reg|register|changepass|changepassword|cpw|pin|bankpin|totp|2fa|auth|password|pass)\b",
    re.I,
)
_IP_RE = re.compile(r"\b\d{1,3}(?:\.\d{1,3}){3}\b")
_CHAT_LINE_RE = re.compile(
    r"^\[(\d{2}:\d{2}:\d{2})\].*?:\s*(?:System chat:\s*)?(?:\[[^\]]+\]\s*)*(?:<(?:\[[^\]]+\]\s*)?([A-Za-z0-9_]{2,20})>\s*|([A-Za-z0-9_]{2,20})\s*[»:]\s*)(.+)$"
)
_CMD_LINE_RE = re.compile(
    r"^\[(\d{2}:\d{2}:\d{2})\].*?:\s*(?:System chat:\s*)?(?:\[[^\]]+\]\s*)*([A-Za-z0-9_]{2,20})\s+issued server command:\s*(.+)$"
)
_JOIN_LINE_RE = re.compile(
    r"^\[(\d{2}:\d{2}:\d{2})\].*?:\s*(?:System chat:\s*)?(?:\[[^\]]+\]\s*)*([A-Za-z0-9_]{2,20})\s+(joined the game|left the game|lost connection:.*)$"
)
_DEATH_LINE_RE = re.compile(
    r"^\[(\d{2}:\d{2}:\d{2})\].*?:\s*(?:System chat:\s*)?(?:\[[^\]]+\]\s*)*([A-Za-z0-9_]{2,20})\s+((?:died\b|was slain|was shot|was blown|was obliterated|fell from|fell off|burned|drowned|tried to swim|hit the ground|starved|suffocated|withered|froze|was killed|went up in flames|walked into|discovered the floor).*)$"
)
_MOD_ERR_RE = re.compile(r"^\[(\d{2}:\d{2}:\d{2})\].*?/(ERROR|WARN)\]:\s*(.+)$")
_TP_COORD_RE = re.compile(r"\[([+-]?\d+(?:\.\d+)?),\s*([+-]?\d+(?:\.\d+)?),\s*([+-]?\d+(?:\.\d+)?)\]")


def _mask_ip(ip: str, full_access: bool) -> str:
    s = str(ip or "").strip()
    if not s:
        return ""
    if full_access:
        return s
    parts = s.split(".")
    if len(parts) == 4:
        return f"{parts[0]}.{parts[1]}.*.*"
    return "hidden"


def _sanitize_cmd(raw: str) -> str:
    s = str(raw or "").strip()
    if _SENSITIVE_CMD_RE.match(s):
        head = s.split(None, 1)[0]
        return f"{head} ***"
    return s[:220]


def _ts_ms(val: Any) -> int:
    try:
        n = int(float(val or 0))
    except (TypeError, ValueError):
        return 0
    if n <= 0:
        return 0
    return n if n > 10**12 else n * 1000


def _read_recent_mc_logs() -> list[dict[str, Any]]:
    now = time.monotonic()
    if _LOG_CACHE["at"] > 0.0 and now - _LOG_CACHE["at"] < _LOG_TTL_SECONDS:
        return _LOG_CACHE["entries"]

    parsed: list[dict[str, Any]] = []
    max_files_per_dir = 6
    max_bytes_plain = 12 * 1024 * 1024  # latest.log (cached 25s)

    for log_dir in _LOG_DIRS:
        try:
            if not log_dir.is_dir():
                continue
            source_label = "fabric" if "fabric-test" in str(log_dir) else "archive"
            candidates = []
            for f in log_dir.iterdir():
                try:
                    if f.is_file() and (f.name == "latest.log" or f.name.endswith(".log.gz")):
                        candidates.append((f.stat().st_mtime, f))
                except OSError:
                    continue
            candidates.sort(key=lambda x: x[0], reverse=True)
            files = [f for _, f in candidates[:max_files_per_dir]]
        except OSError:
            continue

        for fp in files:
            try:
                day_hint = fp.name[:10] if re.match(r"^\d{4}-\d{2}-\d{2}", fp.name) else time.strftime("%Y-%m-%d", time.localtime(fp.stat().st_mtime))
                mtime_ms = int(fp.stat().st_mtime * 1000)
                if fp.name.endswith(".gz"):
                    with gzip.open(fp, "rt", encoding="utf-8", errors="replace") as fh:
                        lines = fh.readlines()[-2000:]
                else:
                    size = fp.stat().st_size
                    with fp.open("rb") as fh:
                        if size > max_bytes_plain:
                            fh.seek(size - max_bytes_plain)
                            fh.readline()
                        lines = fh.read().decode("utf-8", errors="replace").splitlines()[-50000:]
            except OSError:
                continue

            for idx, raw in enumerate(lines):
                if not raw.startswith("["):
                    continue
                low_raw = raw.lower()
                has_mod_err = ("/error]:" in low_raw) and ("copimine" in low_raw or "ru.copimine" in low_raw or "rift" in low_raw)
                if (
                    not has_mod_err
                    and "issued server command:" not in raw
                    and "joined the game" not in raw
                    and "left the game" not in raw
                    and "lost connection:" not in raw
                    and "was " not in raw
                    and " died" not in raw
                    and "fell " not in raw
                    and "burned" not in raw
                    and "drowned" not in raw
                    and "Async Chat" not in raw
                    and "<" not in raw
                    and "»" not in raw
                ):
                    continue
                line = raw.strip()
                if has_mod_err:
                    m = _MOD_ERR_RE.match(line)
                    if m:
                        hhmm, _lvl, msg = m.groups()
                        parsed.append({
                            "kind": "mod_error",
                            "player": "",
                            "playerLow": "",
                            "timeLabel": f"{day_hint} {hhmm}",
                            "at": mtime_ms - (len(lines) - idx),
                            "text": _IP_RE.sub("<ip>", msg)[:320],
                            "source": source_label,
                        })
                        continue
                if "issued server command:" in line:
                    m = _CMD_LINE_RE.match(line)
                    if m:
                        hhmm, nick, cmd = m.groups()
                        parsed.append({
                            "kind": "command",
                            "player": nick,
                            "playerLow": nick.lower(),
                            "timeLabel": f"{day_hint} {hhmm}",
                            "at": mtime_ms - (len(lines) - idx),
                            "text": _sanitize_cmd(_IP_RE.sub("<ip>", cmd)),
                            "source": source_label,
                        })
                        continue
                if "joined the game" in line or "left the game" in line or "lost connection:" in line:
                    m = _JOIN_LINE_RE.match(line)
                    if m:
                        hhmm, nick, msg = m.groups()
                        kind = "join" if "joined" in msg else "quit"
                        parsed.append({
                            "kind": kind,
                            "player": nick,
                            "playerLow": nick.lower(),
                            "timeLabel": f"{day_hint} {hhmm}",
                            "at": mtime_ms - (len(lines) - idx),
                            "text": _IP_RE.sub("<ip>", msg)[:240],
                            "source": source_label,
                        })
                        continue
                m = _DEATH_LINE_RE.match(line)
                if m:
                    hhmm, nick, msg = m.groups()
                    parsed.append({
                        "kind": "death",
                        "player": nick,
                        "playerLow": nick.lower(),
                        "timeLabel": f"{day_hint} {hhmm}",
                        "at": mtime_ms - (len(lines) - idx),
                        "text": _IP_RE.sub("<ip>", msg)[:240],
                        "source": source_label,
                    })
                    continue
                if ("Async Chat" in line or "<" in line or "»" in line) and "System chat:" not in line:
                    m = _CHAT_LINE_RE.match(line)
                    if m:
                        hhmm, nick1, nick2, msg = m.groups()
                        nick = nick1 or nick2 or ""
                        if nick and msg:
                            parsed.append({
                                "kind": "chat",
                                "player": nick,
                                "playerLow": nick.lower(),
                                "timeLabel": f"{day_hint} {hhmm}",
                                "at": mtime_ms - (len(lines) - idx),
                                "text": _IP_RE.sub("<ip>", msg)[:320],
                                "source": source_label,
                            })
                            continue
    parsed.sort(key=lambda r: r["at"], reverse=True)
    _LOG_CACHE["at"] = now
    _LOG_CACHE["entries"] = parsed
    return parsed


def _resolve_target(db, identifier: str) -> dict[str, Any]:
    ident = str(identifier or "").strip()
    if not ident:
        fail(400, "invalid_player", "Не указан игрок.")
    low = ident.lower()
    row = db.execute(
        "SELECT * FROM cm_site_users "
        "WHERE id=%s OR name_norm=%s OR (minecraft_uuid<>'' AND LOWER(minecraft_uuid)=%s) "
        "OR (minecraft_name<>'' AND LOWER(minecraft_name)=%s) "
        "ORDER BY (id=%s) DESC, (name_norm=%s) DESC LIMIT 1",
        (ident, low, low, low, ident, low),
    ).fetchone()
    if row:
        return dict(row)
    act = db.execute(
        "SELECT player_uuid, player_name FROM cmv7_player_activity "
        "WHERE LOWER(player_uuid)=%s OR LOWER(player_name)=%s "
        "ORDER BY time DESC LIMIT 1",
        (low, low),
    ).fetchone()
    if act:
        return {
            "id": str(act["player_uuid"]),
            "name": str(act["player_name"] or ident),
            "display_name": str(act["player_name"] or ident),
            "minecraft_uuid": str(act["player_uuid"]),
            "minecraft_name": str(act["player_name"] or ident),
            "role": "player",
            "enabled": 1,
            "email": "",
            "created_s": 0,
            "game_only": True,
        }
    fail(404, "not_found", "Игрок не найден.")


def _safe_query(db, sql: str, params: tuple[Any, ...] = ()) -> list[dict[str, Any]]:
    sp = "cmdos_sp"
    try:
        db.execute(f"SAVEPOINT {sp}")
        rows = [dict(r) for r in db.execute(sql, params).fetchall()]
        db.execute(f"RELEASE SAVEPOINT {sp}")
        return rows
    except Exception:
        try:
            db.execute(f"ROLLBACK TO SAVEPOINT {sp}")
            db.execute(f"RELEASE SAVEPOINT {sp}")
        except Exception:
            pass
        return []


def _build_dossier(request: Request, identifier: str, q: str = "", kind: str = "all", limit: int = 200) -> dict[str, Any]:
    actor = current_user(request, "players.view")
    perms = set(PERMISSIONS.get(actor.get("role", ""), []))
    is_admin = RANK.get(actor.get("role", ""), 0) >= RANK.get("admin", 70)
    can_logs = "logs.view" in perms or is_admin
    can_moderate = "players.moderate" in perms or is_admin
    can_inventory = "inventory.view" in perms or is_admin
    can_server = "server.manage" in perms
    limit = max(20, min(int(limit or 200), 500))
    needle = str(q or "").strip().lower()
    kind_filter = str(kind or "all").strip().lower()
    now_s = int(time.time())

    database = request.app.state.database
    with database.transaction() as db:
        u = _resolve_target(db, identifier)
        uid = str(u.get("id") or "")
        uname = str(u.get("name") or "")
        mc_uuid = str(u.get("minecraft_uuid") or "")
        mc_name = str(u.get("minecraft_name") or uname)
        names_low = {n.lower() for n in (uname, mc_name) if n}
        if mc_uuid:
            names_low.add(mc_uuid.lower())

        # Balances & PIN status
        ar_bal = cm_bal = 0
        pin_set = False
        if mc_uuid and not database.sqlite:
            ar_row = db.execute("SELECT balance FROM cmv4_bank_accounts WHERE owner_uuid=%s AND currency='AR' LIMIT 1", (mc_uuid,)).fetchone()
            ar_bal = int(ar_row["balance"] or 0) if ar_row else 0
            cm_row = db.execute("SELECT balance FROM donation_accounts WHERE player_uuid=%s LIMIT 1", (mc_uuid,)).fetchone()
            cm_bal = int(cm_row["balance"] or 0) if cm_row else 0
            pin_row = db.execute("SELECT pin_hash FROM bank_pin_hashes WHERE minecraft_uuid=%s LIMIT 1", (mc_uuid,)).fetchone()
            pin_set = bool(pin_row and str(pin_row["pin_hash"] or "").strip())

        # Launcher usage detection (sessions + events + crashes strictly for this player)
        lnch_sessions = _safe_query(
            db,
            "SELECT id, device_name, os_name, created_s, last_used_s, revoked_s, access_expires_s "
            "FROM cm_launcher_sessions WHERE user_id=%s ORDER BY last_used_s DESC LIMIT 20",
            (uid,),
        ) if not u.get("game_only") else []

        lnch_events = _safe_query(
            db,
            "SELECT id, event_type, mc_name, launcher_version, mod_version, voicechat_version, "
            "os_info, details_json, ip_mask, created_s "
            "FROM cm_launcher_events "
            "WHERE user_id=%s AND (event_type<>'anticheat_violation' OR %s=1) "
            "ORDER BY created_s DESC LIMIT 60",
            (uid, int(is_admin and can_logs)),
        ) if not u.get("game_only") else []
        ac_reports = list_reports(db, uid, is_admin=is_admin and can_logs, game_only=bool(u.get("game_only")))

        crash_rows = _safe_query(
            db,
            "SELECT id, fingerprint, kind, status, user_id, mc_name, launcher_version, mc_version, "
            "mod_version, os_info, java_info, exit_code, error_summary, LENGTH(log_tail) AS log_bytes, "
            "created_s "
            "FROM cm_launcher_crashes "
            "WHERE (user_id<>'' AND user_id=%s) OR LOWER(mc_name)=%s OR LOWER(mc_name)=%s "
            "ORDER BY created_s DESC LIMIT 50",
            (uid, mc_name.lower(), uname.lower()),
        )

        # Locations & Activity (cmv7_player_activity)
        activity_rows = []
        if mc_uuid or mc_name:
            activity_rows = _safe_query(
                db,
                "SELECT time, player_uuid, player_name, type, world, x, y, z, details "
                "FROM cmv7_player_activity "
                "WHERE (player_uuid<>'' AND player_uuid=%s) OR LOWER(player_name)=%s "
                "ORDER BY time DESC LIMIT 250",
                (mc_uuid, mc_name.lower()),
            )

        # Inventory snapshots (also contain world, x, y, z, health, food!)
        snap_rows = []
        if mc_uuid or mc_name:
            snap_rows = _safe_query(
                db,
                "SELECT id, time, source, world, x, y, z, health, food, ar_inventory, ar_ender, "
                "LENGTH(COALESCE(inventory_json,'')) AS inv_bytes "
                "FROM cmv7_inventory_snapshots "
                "WHERE (player_uuid<>'' AND player_uuid=%s) OR LOWER(player_name)=%s "
                "ORDER BY time DESC LIMIT 80",
                (mc_uuid, mc_name.lower()),
            )

        # Site audit logs targeting or performed by this player
        audit_rows = []
        if can_logs:
            audit_rows = _safe_query(
                db,
                "SELECT id, actor_name, action, target, reason, details, created_s "
                "FROM cm_site_audit "
                "WHERE (actor_id=%s OR target=%s OR LOWER(actor_name)=%s OR LOWER(target)=%s) "
                "AND (action<>'launcher.anticheat_violation' OR actor_id=%s) "
                "ORDER BY created_s DESC LIMIT 180",
                (uid, uid, uname.lower(), mc_name.lower(), uid),
            )
            game_audits = _safe_query(
                db,
                "SELECT id, time, actor, action, details FROM cmv4_audit_events "
                "WHERE LOWER(actor)=%s OR LOWER(actor)=%s OR LOWER(details::text) LIKE %s "
                "ORDER BY time DESC LIMIT 120",
                (uname.lower(), mc_name.lower(), f"%{mc_name.lower()}%"),
            )
            art_audits = _safe_query(
                db,
                "SELECT audit_id AS id, created_at AS time, actor, action, target_id, details FROM artifact_audit_log "
                "WHERE LOWER(actor)=%s OR LOWER(target_id)=%s OR LOWER(COALESCE(details::text,'')) LIKE %s "
                "ORDER BY created_at DESC LIMIT 80",
                (mc_name.lower(), mc_uuid.lower() if mc_uuid else "__none__", f"%{mc_name.lower()}%"),
            )
        else:
            game_audits = []
            art_audits = []

        # Logins & active site sessions
        login_rows = _safe_query(
            db,
            "SELECT result, ip, user_agent, created_s FROM cm_site_login_events "
            "WHERE user_id=%s OR LOWER(name)=%s ORDER BY created_s DESC LIMIT 40",
            (uid, uname.lower()),
        ) if not u.get("game_only") else []

        sess_rows = _safe_query(
            db,
            "SELECT created_s, expires_s, revoked_s, ip, user_agent FROM cm_site_sessions "
            "WHERE user_id=%s ORDER BY created_s DESC LIMIT 25",
            (uid,),
        ) if not u.get("game_only") else []

        # Finance & Purchases
        ar_orders = _safe_query(
            db,
            "SELECT purchase_id AS id, item_id, price_ar AS total, status, created_at FROM artifact_purchases "
            "WHERE player_uuid=%s ORDER BY created_at DESC LIMIT 50",
            (mc_uuid,),
        ) if mc_uuid else []

        cm_orders = _safe_query(
            db,
            "SELECT id, item_id, price_donation AS total, status, created_at FROM donation_purchases "
            "WHERE player_uuid=%s ORDER BY created_at DESC LIMIT 50",
            (mc_uuid,),
        ) if mc_uuid else []

        ar_ledger = _safe_query(
            db,
            "SELECT tx_id, tx_type, amount, balance_after, counterparty_account_id, actor, details, created_at "
            "FROM cmv4_bank_ledger WHERE player_uuid=%s ORDER BY created_at DESC LIMIT 60",
            (mc_uuid,),
        ) if mc_uuid else []

        cm_ledger = _safe_query(
            db,
            "SELECT id, delta, balance_after, reason, actor, source, created_at "
            "FROM donation_balance_ledger WHERE player_uuid=%s ORDER BY created_at DESC LIMIT 60",
            (mc_uuid,),
        ) if mc_uuid else []

        # Support tickets & messages
        tickets = _safe_query(
            db,
            "SELECT id, type, title, status, priority, created_s, updated_s FROM cm_site_tickets "
            "WHERE user_id=%s ORDER BY updated_s DESC LIMIT 30",
            (uid,),
        ) if not u.get("game_only") else []

        ticket_msgs = _safe_query(
            db,
            "SELECT m.ticket_id, m.actor_name, m.actor_role, m.body, m.created_s "
            "FROM cm_site_ticket_messages m JOIN cm_site_tickets t ON t.id=m.ticket_id "
            "WHERE t.user_id=%s ORDER BY m.created_s DESC LIMIT 60",
            (uid,),
        ) if not u.get("game_only") else []

        # Moderation checks
        checks = _safe_query(
            db,
            "SELECT time, admin_name, action, active, details FROM cmv7_player_checks "
            "WHERE player_uuid=%s OR LOWER(player_name)=%s ORDER BY time DESC LIMIT 40",
            (mc_uuid, mc_name.lower()),
        ) if (mc_uuid or mc_name) else []

    # Build unified timeline + chat/locations arrays
    timeline: list[dict[str, Any]] = []
    locations: list[dict[str, Any]] = []
    seen_loc = set()
    world_counts: dict[str, int] = {}

    def push_loc(at_ms: int, world: str, x: Any, y: Any, z: Any, source: str):
        if x is None or y is None or z is None or not world:
            return
        try:
            xi, yi, zi = int(round(float(x))), int(round(float(y))), int(round(float(z)))
        except (TypeError, ValueError):
            return
        world_counts[world] = world_counts.get(world, 0) + 1
        bucket = (world, xi // 8, yi // 8, zi // 8, source)
        if bucket in seen_loc and len(locations) > 20:
            return
        seen_loc.add(bucket)
        locations.append({
            "at": at_ms,
            "world": world,
            "x": xi, "y": yi, "z": zi,
            "source": source,
            "tp": f"/tp {mc_name} {xi} {yi} {zi}",
        })

    for row in activity_rows:
        at = _ts_ms(row.get("time"))
        rtype = str(row.get("type") or "").upper()
        world = str(row.get("world") or "")
        x, y, z = row.get("x"), row.get("y"), row.get("z")
        det = _sanitize_cmd(_IP_RE.sub("<ip>", str(row.get("details") or "")))
        if rtype == "COMMAND":
            k = "command"
            label = f"Команда: {det}"
        elif rtype == "JOIN":
            k = "join"
            label = "Вход на сервер" + (f" ({det})" if det else "")
        elif rtype == "QUIT":
            k = "quit"
            label = "Выход с сервера" + (f" ({det})" if det else "")
        else:
            k = "location"
            label = f"{rtype}: {det}"
        push_loc(at, world, x, y, z, rtype or "ACTIVITY")
        timeline.append({"kind": k, "at": at, "world": world, "x": x, "y": y, "z": z, "text": label, "source": "game-db"})

    for row in snap_rows:
        at = _ts_ms(row.get("time"))
        push_loc(at, str(row.get("world") or ""), row.get("x"), row.get("y"), row.get("z"), f"SNAP:{row.get('source') or 'auto'}")

    # Server log chat/commands/joins/deaths + player-linked mod errors
    chat_entries: list[dict[str, Any]] = []
    saw_game_join_in_logs = False
    for entry in _read_recent_mc_logs():
        if entry["kind"] == "mod_error":
            # Include mod errors mentioning this player in their dossier timeline
            if any(n in entry["text"].lower() for n in names_low if len(n) >= 3):
                timeline.append({
                    "kind": "mod_error",
                    "at": entry["at"],
                    "timeLabel": entry["timeLabel"],
                    "text": entry["text"],
                    "source": f"mod:{entry['source']}",
                })
            continue
        if entry["playerLow"] not in names_low:
            continue
        if entry["kind"] == "join":
            saw_game_join_in_logs = True
        if entry["kind"] == "chat":
            chat_entries.append(entry)
        timeline.append({
            "kind": entry["kind"],
            "at": entry["at"],
            "timeLabel": entry["timeLabel"],
            "text": entry["text"],
            "source": f"log:{entry['source']}",
        })

    # Launcher events & crashes into unified timeline
    last_lnch_ver = ""
    last_mod_ver = ""
    last_os = ""
    last_lnch_seen_s = 0
    total_launches = 0
    total_ac_flags = 0

    for ev in lnch_events:
        etype = str(ev.get("event_type") or "")
        ts_s = int(ev.get("created_s") or 0)
        if ts_s > last_lnch_seen_s:
            last_lnch_seen_s = ts_s
        if not last_lnch_ver and ev.get("launcher_version"):
            last_lnch_ver = str(ev.get("launcher_version"))
        if not last_mod_ver and ev.get("mod_version"):
            last_mod_ver = str(ev.get("mod_version"))
        if not last_os and ev.get("os_info"):
            last_os = str(ev.get("os_info"))
        if etype == "launch_start":
            total_launches += 1
        if etype == "anticheat_violation":
            total_ac_flags += 1
        ev_label = {
            "heartbeat": "Пульс лаунчера (сессия активна)",
            "launcher_heartbeat": "Пульс лаунчера (сессия активна)",
            "launch_start": "Запуск Minecraft через лаунчер",
            "launch_blocked": "Запуск заблокирован (бан)",
            "launch_exit": "Выход из Minecraft",
            "anticheat_violation": "Сигнал античита лаунчера",
            "update_applied": "Обновлён лаунчер / мод",
        }.get(etype, etype)
        if etype != "heartbeat":  # keep timeline clean; heartbeats reflected in launcherStatus
            timeline.append({
                "kind": "anticheat" if etype == "anticheat_violation" else "launcher",
                "at": _ts_ms(ts_s),
                "text": f"{ev_label} (v{ev.get('launcher_version') or '?'})",
                "source": "launcher",
            })

    for srow in lnch_sessions:
        ts_s = int(srow.get("last_used_s") or srow.get("created_s") or 0)
        if ts_s > last_lnch_seen_s:
            last_lnch_seen_s = ts_s
        if not last_os and srow.get("os_name"):
            last_os = str(srow.get("os_name"))

    active_lnch_sessions = sum(
        1 for s in lnch_sessions
        if not s.get("revoked_s") and int(s.get("access_expires_s") or 0) > now_s
    )
    used_launcher = bool(lnch_sessions or lnch_events or any(c.get("launcher_version") and c.get("launcher_version") != "mod-server" for c in crash_rows))
    seen_in_game = bool(activity_rows or snap_rows or saw_game_join_in_logs)
    client_source = "launcher" if used_launcher else ("mod_only" if seen_in_game else "unknown")

    for cr in crash_rows:
        ckind = "mod_error" if cr.get("kind") == "mod_error" else "crash"
        timeline.append({
            "kind": ckind,
            "at": _ts_ms(cr.get("created_s")),
            "text": f"{'Ошибка мода' if ckind == 'mod_error' else 'Сбой'}: {cr.get('error_summary')}",
            "source": f"crash:{cr.get('id')}",
        })

    for row in audit_rows:
        timeline.append({
            "kind": "audit",
            "at": _ts_ms(row.get("created_s")),
            "actor": row.get("actor_name"),
            "text": f"{row.get('action')} → {row.get('target') or ''}" + (f" ({row.get('reason')})" if row.get("reason") else ""),
            "source": "site-audit",
        })
    for row in game_audits:
        timeline.append({
            "kind": "audit",
            "at": _ts_ms(row.get("time")),
            "actor": row.get("actor"),
            "text": f"{row.get('action')}: {_IP_RE.sub('<ip>', str(row.get('details') or ''))[:180]}",
            "source": "game-audit",
        })
    for row in art_audits:
        timeline.append({
            "kind": "shop",
            "at": _ts_ms(row.get("time")),
            "actor": row.get("actor"),
            "text": f"{row.get('action')}: {str(row.get('details') or '')[:160]}",
            "source": "artifact-audit",
        })
    for row in ar_orders:
        timeline.append({"kind": "shop", "at": _ts_ms(row.get("created_at")), "text": f"Покупка AR: {row.get('item_id')} ({row.get('total')} AR, {row.get('status')})", "source": "shop"})
    for row in cm_orders:
        timeline.append({"kind": "shop", "at": _ts_ms(row.get("created_at")), "text": f"Покупка CM: {row.get('item_id')} ({row.get('total')} CM, {row.get('status')})", "source": "shop"})
    for row in ar_ledger:
        timeline.append({"kind": "finance", "at": _ts_ms(row.get("created_at")), "text": f"AR {row.get('tx_type')}: {row.get('amount')} (после: {row.get('balance_after')})", "source": "bank-ar"})
    for row in cm_ledger:
        timeline.append({"kind": "finance", "at": _ts_ms(row.get("created_at")), "text": f"CM {row.get('reason')}: {row.get('delta')} (после: {row.get('balance_after')})", "source": "bank-cm"})
    for row in login_rows:
        timeline.append({"kind": "login", "at": _ts_ms(row.get("created_s")), "text": f"Вход на сайт: {row.get('result')} · IP {_mask_ip(row.get('ip'), is_admin)} · {str(row.get('user_agent') or '')[:60]}", "source": "auth"})
    for row in ticket_msgs:
        timeline.append({"kind": "ticket", "at": _ts_ms(row.get("created_s")), "actor": row.get("actor_name"), "text": f"Тикет #{row.get('ticket_id')}: {str(row.get('body') or '')[:180]}", "source": "ticket"})
    for row in checks:
        timeline.append({"kind": "sanction", "at": _ts_ms(row.get("time")), "actor": row.get("admin_name"), "text": f"Проверка: {row.get('action')} ({'активна' if row.get('active') else 'завершена'})", "source": "mod-check"})

    timeline.sort(key=lambda r: int(r.get("at") or 0), reverse=True)
    locations.sort(key=lambda r: int(r.get("at") or 0), reverse=True)

    counts: dict[str, int] = {"all": len(timeline)}
    for ev in timeline:
        k = ev.get("kind", "other")
        counts[k] = counts.get(k, 0) + 1

    filtered = []
    for ev in timeline:
        if kind_filter != "all" and ev.get("kind") != kind_filter:
            continue
        if needle:
            hay = " ".join(str(ev.get(x) or "") for x in ("text", "actor", "world", "source", "timeLabel")).lower()
            if needle not in hay:
                continue
        filtered.append(ev)
        if len(filtered) >= limit:
            break

    chat_filtered = [c for c in chat_entries if not needle or needle in c["text"].lower()][:150]

    # Live online + real-time telemetry (dim, coords, active trip, hp/food/ping) via 2s-cached bridge
    online = False
    live_telemetry: dict[str, Any] | None = None
    if mc_uuid:
        try:
            now_mono = time.monotonic()
            cached = None
            with _LIVE_INV_LOCK:
                if _LIVE_INV_CACHE["data"] is not None and (now_mono - _LIVE_INV_CACHE["at"]) < 2.5:
                    cached = _LIVE_INV_CACHE["data"]
            if cached is None:
                st_lw, data_lw = _server_watchlist_request("GET", "/internal/admin/live-world?includeItems=0")
                if st_lw == 200 and isinstance(data_lw, dict) and data_lw.get("ok"):
                    cached = data_lw
            if isinstance(cached, dict):
                for lp in cached.get("players") or []:
                    if str(lp.get("uuid") or "").lower() == mc_uuid.lower():
                        online = True
                        live_telemetry = {
                            "online": True,
                            "dim": lp.get("dim", "overworld"),
                            "x": lp.get("x"),
                            "y": lp.get("y"),
                            "z": lp.get("z"),
                            "hp": lp.get("hp"),
                            "maxHp": lp.get("maxHp"),
                            "food": lp.get("food"),
                            "ping": lp.get("ping"),
                            "gamemode": lp.get("gamemode"),
                            "vanished": bool(lp.get("vanished")),
                            "frozen": bool(lp.get("frozen")),
                            "tripActive": bool(lp.get("tripActive")),
                            "tripMode": str(lp.get("tripMode") or ""),
                            "tripName": str(lp.get("tripName") or ""),
                            "tripRemainingSec": int(lp.get("tripRemainingSec") or 0),
                            "resonanceLoad": int(lp.get("resonanceLoad") or 0),
                            "resonanceStage": int(lp.get("resonanceStage") or 0),
                        }
                        break
        except Exception:
            pass
    if not online:
        try:
            info = request.app.state.game.health()
            if mc_uuid and info.get("onlinePlayers"):
                online = any(str(p.get("uuid")) == mc_uuid for p in info["onlinePlayers"])
        except Exception:
            pass

    pending_grants_count = 0
    if mc_uuid:
        try:
            with database.transaction() as db:
                tbl = "cm_admin_item_grants" if database.sqlite else "copimine.cm_admin_item_grants"
                gr = _safe_query(
                    db,
                    f"SELECT COUNT(*) AS cnt FROM {tbl} WHERE player_uuid=%s AND status='PENDING'",
                    (mc_uuid,),
                )
                if gr:
                    pending_grants_count = int(gr[0].get("cnt") or 0)
        except Exception:
            pass

    last_loc = locations[0] if locations else None
    last_snap = snap_rows[0] if snap_rows else None
    excl_obj = {"money": False, "activity": False, "registration": False}
    try:
        with database.transaction() as db:
            er = db.execute(
                "SELECT exclude_money, exclude_activity, exclude_registration FROM cm_site_stats_exclusions WHERE id=%s",
                (uid,),
            ).fetchone()
            if er:
                excl_obj = {
                    "money": bool(er["exclude_money"]),
                    "activity": bool(er["exclude_activity"]),
                    "registration": bool(er["exclude_registration"]),
                }
    except Exception:
        pass

    return {
        "ok": True,
        "player": {
            "id": uid,
            "name": uname,
            "displayName": u.get("display_name") or mc_name or uname,
            "minecraftName": mc_name,
            "minecraftUuid": mc_uuid,
            "role": u.get("role", "player"),
            "enabled": bool(u.get("enabled", 1)),
            "blockedReason": str(u.get("blocked_reason") or ""),
            "blockedUntil": _ts_ms(u.get("blocked_until_s")),
            "emailVerified": bool(u.get("email_verified")),
            "gameOnly": bool(u.get("game_only")),
            "email": (u.get("email") or "") if is_admin else "",
            "createdAt": _ts_ms(u.get("created_s")),
            "lastLoginAt": _ts_ms(u.get("last_login_s")),
            "exclusions": excl_obj,
            "online": online,
            "AR": ar_bal,
            "CM": cm_bal,
            "pinSet": pin_set,
            "lastWorld": (live_telemetry["dim"] if live_telemetry else (last_loc["world"] if last_loc else "")),
            "lastCoords": (
                f"{int(round(float(live_telemetry['x'])))}, {int(round(float(live_telemetry['y'])))}, {int(round(float(live_telemetry['z'])))}"
                if (live_telemetry and live_telemetry.get("x") is not None)
                else (f"{last_loc['x']}, {last_loc['y']}, {last_loc['z']}" if last_loc else "")
            ),
            "lastHealth": live_telemetry["hp"] if live_telemetry else (last_snap.get("health") if last_snap else None),
            "lastFood": live_telemetry["food"] if live_telemetry else (last_snap.get("food") if last_snap else None),
            "pendingGrantsCount": pending_grants_count,
        },
        "liveTelemetry": live_telemetry,
        "launcherStatus": {
            "usedLauncher": used_launcher,
            "clientSource": client_source,
            "activeSessions": active_lnch_sessions,
            "totalSessions": len(lnch_sessions),
            "totalEvents": len(lnch_events),
            "totalLaunches": total_launches,
            "totalAnticheatFlags": ac_reports["total"] if ac_reports is not None else 0,
            "lastLauncherSeenAt": _ts_ms(last_lnch_seen_s),
            "lastLauncherVersion": last_lnch_ver,
            "lastModVersion": last_mod_ver,
            "lastOsInfo": last_os,
            "heartbeatLive": bool(last_lnch_seen_s and (now_s - last_lnch_seen_s) <= 180),
        },
        "crashes": [
            {
                "id": c["id"],
                "fingerprint": c["fingerprint"],
                "kind": c["kind"],
                "status": c["status"],
                "launcherVersion": c["launcher_version"],
                "mcVersion": c["mc_version"],
                "modVersion": c["mod_version"],
                "osInfo": c["os_info"],
                "javaInfo": c["java_info"],
                "exitCode": c["exit_code"],
                "errorSummary": c["error_summary"],
                "logBytes": int(c.get("log_bytes") or 0),
                "createdAt": _ts_ms(c["created_s"]),
            }
            for c in crash_rows
        ],
        "anticheatAttempts": ac_reports,
        "launcherEvents": [
            {
                "id": ev["id"],
                "eventType": ev["event_type"],
                "launcherVersion": ev["launcher_version"],
                "modVersion": ev["mod_version"],
                "osInfo": ev["os_info"],
                "createdAt": _ts_ms(ev["created_s"]),
                "details": json.dumps(read_report(ev.get("details_json")), ensure_ascii=False) if ev["event_type"] == "anticheat_violation" else (ev.get("details_json") or "{}"),
            }
            for ev in lnch_events[:30]
        ],
        "permissions": {
            "canModerate": can_moderate,
            "canLogs": can_logs,
            "canInventory": can_inventory,
            "canServer": can_server,
            "isAdmin": is_admin,
            "canAccounts": "accounts.manage" in perms,
            "canRecovery": "recovery.manage" in perms,
            "canEconomy": "economy.manage" in perms,
            "canAnalytics": "analytics.read" in perms,
        },
        "counts": counts,
        "worldCounts": world_counts,
        "locations": locations[:120],
        "chat": chat_filtered,
        "timeline": filtered,
        "snapshots": [
            {
                "id": str(r.get("id")),
                "at": _ts_ms(r.get("time")),
                "source": r.get("source"),
                "world": r.get("world"),
                "x": r.get("x"), "y": r.get("y"), "z": r.get("z"),
                "health": r.get("health"), "food": r.get("food"),
                "arInv": r.get("ar_inventory"), "arEnder": r.get("ar_ender"),
                "bytes": r.get("inv_bytes"),
            }
            for r in snap_rows[:25]
        ],
        "sessions": [
            {
                "createdAt": _ts_ms(r.get("created_s")),
                "expiresAt": _ts_ms(r.get("expires_s")),
                "revoked": bool(r.get("revoked_s")),
                "ip": _mask_ip(r.get("ip"), is_admin),
                "device": str(r.get("user_agent") or "")[:90],
            }
            for r in sess_rows
        ],
        "tickets": [
            {
                "id": str(r.get("id")),
                "type": r.get("type") or "",
                "priority": r.get("priority") or "normal",
                "title": r.get("title"),
                "status": r.get("status"),
                "at": _ts_ms(r.get("updated_s") or r.get("created_s")),
            }
            for r in tickets
        ],
        "finance": {
            "arOrders": ar_orders[:25],
            "cmOrders": cm_orders[:25],
            "arLedger": ar_ledger[:25],
            "cmLedger": cm_ledger[:25],
        },
    }


def _server_watchlist_request(method, path, payload=None):
    # Existing fixed loopback authenticated bridge; no user-controlled URL or token.
    from .admin_console import _bridge_request
    try:
        status, data = _bridge_request(method, path, payload)
        return status, data
    except Exception:
        return 503, {"ok":False,"available":False}


def _watch_uuid(value):
    try:
        return str(uuid.UUID(str(value)))
    except (ValueError,TypeError,AttributeError):
        return None


def _watch_for_player(value):
    target = _watch_uuid(value)
    if not target:
        return {"available":True,"linked":False,"watch":None}
    status, data = _server_watchlist_request("GET", "/internal/admin/anticheat-watchlist?uuid="+target)
    if status != 200 or not data.get("available") or "watch" not in data:
        return {"available":False,"linked":True,"watch":None}
    return {"available":True,"durable":bool(data.get("durable",False)),"linked":True,"watch":data["watch"]}


def _watch_admin(request, fresh=False):
    actor = current_user(request, "logs.view", fresh=fresh)
    if RANK.get(actor.get("role",""),0) < RANK["admin"]:
        fail(403,"forbidden","Недостаточно прав.")
    return actor


@router.get("/api/v6/admin/anticheat/watchlist")
def server_watchlist(request: Request, response: Response):
    _watch_admin(request)
    response.headers["Cache-Control"]="private, no-store"
    status, data = _server_watchlist_request("GET", "/internal/admin/anticheat-watchlist")
    if status!=200 or not data.get("available"):
        return {"available":False,"players":[]}
    return data


@router.get("/api/v6/admin/players/{identifier}/watchlist")
def player_watchlist(request:Request, identifier:str, response:Response):
    _watch_admin(request)
    response.headers["Cache-Control"]="private, no-store"
    with request.app.state.database.transaction() as db:
        target=_resolve_target(db,identifier)
    return _watch_for_player(target.get("minecraft_uuid"))


@router.post("/api/v6/admin/players/{identifier}/watchlist/clear")
def clear_player_watchlist(request:Request, identifier:str, body:dict, response:Response):
    actor=_watch_admin(request,fresh=True)
    current_user(request,"players.moderate",fresh=True)
    response.headers["Cache-Control"]="private, no-store"
    if set(body)!={"revision","reason","confirmed"} or body.get("confirmed") is not True:
        fail(400,"confirmation_required","Явно подтвердите снятие наблюдения.")
    revision=body["revision"]
    reason=body["reason"]
    if isinstance(revision,bool) or not isinstance(revision,int) or revision<1 or not isinstance(reason,str) or not 5<=len(reason.strip())<=200 or any(ord(x)<32 for x in reason):
        fail(400,"invalid_review","Укажите причину проверки (5–200 символов).")
    database=request.app.state.database
    with database.transaction() as db:
        target=_resolve_target(db,identifier)
    check_hierarchy(actor,target)
    if target.get("game_only"):
        fail(403,"linked_account_required","Для снятия наблюдения нужна связанная учётная запись с подтверждённой ролью.")
    target_uuid=_watch_uuid(target.get("minecraft_uuid"))
    if not target_uuid or target_uuid == _watch_uuid(actor.get("minecraft_uuid")):
        fail(403,"invalid_target","Нет подтверждённой игровой записи другого игрока.")
    # Existing audited moderation flow. Intent is durable before alteration.
    database.audit(actor,"admin.anticheat.watchlist.clear.request",target["id"],details={"revision":revision,"reason":reason.strip()})
    status, data=_server_watchlist_request("POST","/internal/admin/anticheat-watchlist",{"uuid":target_uuid,"revision":revision})
    if status==409:
        fail(409,"watchlist_changed","Поступил новый сигнал либо наблюдение уже снято. Обновите карточку.")
    if status!=200 or not data.get("ok"):
        fail(503,"watchlist_unavailable","Игровая служба наблюдения недоступна.")
    database.audit(actor,"admin.anticheat.watchlist.cleared",target["id"],details={"revision":revision})
    return {"ok":True,"available":True,"linked":True,"watch":data.get("watch")}


@router.get("/api/v6/admin/players/{identifier}/grief")
def player_grief_inspect(
    request: Request,
    identifier: str,
    response: Response,
    minutes: int = 1440,
    limit: int = 80,
):
    """Инспекция журнала грифа игрока с живого сервера Fabric R127."""
    _watch_admin(request)
    response.headers["Cache-Control"] = "private, no-store"
    minutes = max(1, min(int(minutes), 43200))
    limit = max(1, min(int(limit), 200))
    with request.app.state.database.transaction() as db:
        target = _resolve_target(db, identifier)
    query_player = str(target.get("minecraft_name") or target.get("minecraft_uuid") or target.get("name") or "").strip()
    if not query_player:
        return {"ok": True, "available": False, "reason": "У игрока нет игрового ника.", "recent": []}
    from urllib.parse import quote
    status, data = _server_watchlist_request(
        "GET",
        f"/internal/admin/grief/inspect?player={quote(query_player)}&minutes={minutes}&limit={limit}",
    )
    if status != 200 or not isinstance(data, dict):
        return {"ok": False, "available": False, "reason": "Игровой сервер Fabric R127 недоступен или ещё не перезапущен.", "recent": []}
    data.setdefault("available", True)
    data.setdefault("queryPlayer", query_player)
    return data


@router.post("/api/v6/admin/players/{identifier}/grief/rollback")
async def player_grief_rollback(request: Request, identifier: str, response: Response):
    """Умный 2-фазный откат ущерба (блоки + сундуки/NBT + очистка лавы/TNT) с сайта."""
    actor = _watch_admin(request, fresh=True)
    current_user(request, "players.moderate", fresh=True)
    response.headers["Cache-Control"] = "private, no-store"
    body = await request.json()
    if body.get("confirmed") is not True:
        fail(400, "confirmation_required", "Подтвердите выполнение отката.")
    reason = str(body.get("reason") or "").strip()
    if not 5 <= len(reason) <= 200 or any(ord(c) < 32 for c in reason):
        fail(400, "invalid_reason", "Укажите причину отката (5–200 символов).")
    minutes = max(1, min(int(body.get("minutes") or 1440), 43200))
    mode = str(body.get("mode") or "all").strip().lower()
    if mode not in {"all", "hazards", "breaks", "places"}:
        fail(400, "invalid_mode", "Допустимые режимы: all, hazards, breaks, places.")
    database = request.app.state.database
    with database.transaction() as db:
        target = _resolve_target(db, identifier)
    query_player = str(target.get("minecraft_name") or target.get("minecraft_uuid") or target.get("name") or "").strip()
    if not query_player:
        fail(409, "not_linked", "У аккаунта не указан игровой ник Minecraft.")
    database.audit(
        actor, "admin.grief.rollback.request", target["id"], reason,
        details={"player": query_player, "minutes": minutes, "mode": mode},
    )
    status, data = _server_watchlist_request(
        "POST",
        "/internal/admin/grief/rollback",
        {"player": query_player, "minutes": minutes, "mode": mode, "actor": actor["name"]},
    )
    if status != 200 or not isinstance(data, dict) or not data.get("ok"):
        fail(503, "grief_rollback_failed", (data or {}).get("summary") or (data or {}).get("error") or "Игровой сервер не выполнил откат.")
    database.audit(
        actor, "admin.grief.rollback.done", target["id"], reason,
        details={
            "player": query_player,
            "minutes": minutes,
            "mode": mode,
            "restored": data.get("restored", 0),
            "cleared": data.get("cleared", 0),
            "containers": data.get("containers", 0),
        },
    )
    return data


_LIVE_INV_LOCK = __import__("threading").Lock()
_LIVE_INV_CACHE = {"at": 0.0, "data": None}


@router.get("/api/v6/admin/inventories/live")
def admin_live_inventories(request: Request, response: Response, fresh: int = 0):
    """Лайв-снимок инвентарей и эндер-сундуков ВСЕХ онлайн-игроков с 2-сек кэшем (нулевая нагрузка на TPS)."""
    current_user(request, "inventory.view")
    response.headers["Cache-Control"] = "private, no-store"
    now = time.monotonic()
    with _LIVE_INV_LOCK:
        if not fresh and _LIVE_INV_CACHE["data"] is not None and (now - _LIVE_INV_CACHE["at"]) < 2.0:
            return _LIVE_INV_CACHE["data"]

    qs = "/internal/admin/live-world?includeItems=1" + ("&fresh=1" if fresh else "")
    status, data = _server_watchlist_request("GET", qs)
    if status != 200 or not isinstance(data, dict) or not data.get("ok"):
        return {
            "ok": True,
            "available": False,
            "onlineCount": 0,
            "players": [],
            "reason": "Игровой сервер Fabric R128 недоступен.",
        }

    players = data.get("players") if isinstance(data.get("players"), list) else []
    uuids = [str(p.get("uuid") or "") for p in players if p.get("uuid")]
    site_by_uuid = {}
    if uuids:
        try:
            with request.app.state.database.transaction() as db:
                placeholders = ",".join(["%s"] * len(uuids))
                for row in db.execute(
                    f"SELECT id, name, minecraft_uuid, role FROM cm_site_users WHERE minecraft_uuid IN ({placeholders})",
                    tuple(uuids),
                ).fetchall():
                    drow = dict(row)
                    site_by_uuid[str(drow.get("minecraft_uuid") or "")] = drow
        except Exception:
            pass

    enriched = []
    for p in players:
        uid = str(p.get("uuid") or "")
        su = site_by_uuid.get(uid)
        row = dict(p)
        row["siteUserId"] = str(su["id"]) if su else uid
        row["role"] = str(su.get("role") or "player") if su else "player"
        row["avatarUrl"] = f"/api/v6/skin/{uid}/avatar" if uid else ""
        enriched.append(row)

    payload = {
        "ok": True,
        "available": True,
        "release": data.get("release", "R129"),
        "tps": data.get("tps"),
        "mspt": data.get("mspt"),
        "capturedAtMs": data.get("capturedAtMs") or int(time.time() * 1000),
        "onlineCount": len(enriched),
        "players": enriched,
    }
    with _LIVE_INV_LOCK:
        _LIVE_INV_CACHE["at"] = now
        _LIVE_INV_CACHE["data"] = payload
    return payload


_VANILLA_GRANT_ITEMS = [
    {"id": "minecraft:diamond", "name": "Алмаз", "category": "Ванильные", "custom": False, "image": "assets/materials/diamond.png"},
    {"id": "minecraft:netherite_ingot", "name": "Незеритовый слиток", "category": "Ванильные", "custom": False, "image": "assets/materials/netherite_ingot.png"},
    {"id": "minecraft:elytra", "name": "Элитры", "category": "Ванильные", "custom": False, "image": "assets/materials/elytra.png"},
    {"id": "minecraft:totem_of_undying", "name": "Тотем бессмертия", "category": "Ванильные", "custom": False, "image": "assets/materials/totem_of_undying.png"},
    {"id": "minecraft:enchanted_golden_apple", "name": "Зачарованное золотое яблоко", "category": "Ванильные", "custom": False, "image": "assets/materials/enchanted_golden_apple.png"},
    {"id": "minecraft:shulker_box", "name": "Ящик шалкера", "category": "Ванильные", "custom": False, "image": "assets/materials/shulker_box.png"},
    {"id": "minecraft:beacon", "name": "Маяк", "category": "Ванильные", "custom": False, "image": "assets/materials/beacon.png"},
    {"id": "minecraft:nether_star", "name": "Звезда Незера", "category": "Ванильные", "custom": False, "image": "assets/materials/nether_star.png"},
    {"id": "minecraft:mace", "name": "Булава", "category": "Ванильные", "custom": False, "image": "assets/materials/mace.png"},
    {"id": "minecraft:experience_bottle", "name": "Пузырёк опыта", "category": "Ванильные", "custom": False, "image": "assets/materials/experience_bottle.png"},
    {"id": "minecraft:firework_rocket", "name": "Фейерверк", "category": "Ванильные", "custom": False, "image": "assets/materials/firework_rocket.png"},
    {"id": "minecraft:golden_carrot", "name": "Золотая морковь", "category": "Ванильные", "custom": False, "image": "assets/materials/golden_carrot.png"},
]


@router.get("/api/v6/admin/items/catalog")
def admin_items_catalog(request: Request, response: Response):
    """Единый каталог кастомных артефактов (AR + CM + закрытые + варка) и ванильных предметов для выдачи."""
    current_user(request, "inventory.view")
    response.headers["Cache-Control"] = "private, no-store"
    by_id = {}
    try:
        for row in request.app.state.game.catalog(private=True):
            iid = str(row.get("id") or "").strip()
            if not iid:
                continue
            cur = str(row.get("currency") or "AR").upper()
            cat = "CM-реликвии" if cur == "CM" else ("Закрытые" if row.get("visibility") != "public" else "AR-артефакты")
            by_id[iid] = {
                "id": iid,
                "name": str(row.get("name") or iid),
                "description": str(row.get("description") or ""),
                "category": cat,
                "currency": cur,
                "price": int(row.get("price") or 0),
                "image": str(row.get("image") or ""),
                "custom": True,
            }
    except Exception:
        pass

    # Merge live custom items (including narcotics & newly added Fabric artifacts)
    status, live_cat = _server_watchlist_request("GET", "/internal/admin/items/catalog")
    if status == 200 and isinstance(live_cat, dict):
        for item in live_cat.get("items") or []:
            iid = str(item.get("id") or "").strip()
            if not iid or iid in by_id:
                continue
            by_id[iid] = {
                "id": iid,
                "name": str(item.get("name") or iid),
                "description": "",
                "category": str(item.get("category") or "Кастомные"),
                "currency": "",
                "price": 0,
                "image": f"assets/custom/{iid}.png" if ":" not in iid else "",
                "custom": True,
            }

    for v in _VANILLA_GRANT_ITEMS:
        by_id.setdefault(v["id"], dict(v))

    items = sorted(by_id.values(), key=lambda x: (0 if x.get("custom") else 1, x.get("category", ""), x.get("name", "").lower()))
    return {"ok": True, "items": items}


@router.post("/api/v6/admin/players/{identifier}/items/grant")
async def admin_grant_player_item(request: Request, identifier: str, response: Response):
    """Выдача кастомного или ванильного предмета игроку прямо в инвентарь или в Лавку (/cmshop)."""
    actor = current_user(request, "inventory.manage", fresh=True)
    if RANK.get(actor.get("role", ""), 0) < RANK["admin"]:
        fail(403, "forbidden", "Недостаточно прав для выдачи предметов.")
    response.headers["Cache-Control"] = "private, no-store"
    body = await request.json()
    if not isinstance(body, dict):
        fail(400, "invalid_body", "Неверный формат запроса.")
    item_id = str(body.get("itemId") or "").strip()
    if not re.fullmatch(r"[A-Za-z0-9_:-]{1,100}", item_id):
        fail(400, "invalid_item", "Укажите корректный ID предмета.")
    qty = body.get("qty", 1)
    if isinstance(qty, bool) or not isinstance(qty, int) or not 1 <= qty <= 64:
        fail(400, "invalid_qty", "Количество должно быть от 1 до 64.")
    quality = body.get("quality", 100)
    if isinstance(quality, bool) or not isinstance(quality, int) or not 1 <= quality <= 100:
        fail(400, "invalid_quality", "Чистота должна быть от 1 до 100%.")
    delivery_mode = str(body.get("deliveryMode") or "lavka").strip().lower()
    if delivery_mode not in {"inventory", "lavka"}:
        fail(400, "invalid_mode", "Выберите способ доставки: inventory или lavka.")
    offline_fallback = str(body.get("offlineFallback") or "auto_on_join").strip().lower()
    if offline_fallback not in {"auto_on_join", "lavka"}:
        offline_fallback = "auto_on_join"
    reason = str(body.get("reason") or "").strip()
    if not 3 <= len(reason) <= 200 or any(ord(c) < 32 for c in reason):
        fail(400, "invalid_reason", "Укажите причину выдачи (3–200 символов).")

    database = request.app.state.database
    with database.transaction() as db:
        target = _resolve_target(db, identifier)
    mc_uuid = _watch_uuid(target.get("minecraft_uuid"))
    mc_name = str(target.get("minecraft_name") or target.get("name") or "").strip()
    if not mc_uuid:
        fail(409, "not_linked", "У аккаунта не привязан игровой UUID Minecraft.")

    database.audit(
        actor, "admin.item.grant.request", target["id"], reason,
        details={"itemId": item_id, "qty": qty, "deliveryMode": delivery_mode, "offlineFallback": offline_fallback, "player": mc_name},
    )
    status, data = _server_watchlist_request(
        "POST",
        "/internal/admin/items/grant",
        {
            "playerUuid": mc_uuid,
            "playerName": mc_name,
            "itemId": item_id,
            "qty": qty,
            "quality": quality,
            "deliveryMode": delivery_mode,
            "offlineFallback": offline_fallback,
            "actor": actor["name"],
            "reason": reason,
        },
    )
    if status != 200 or not isinstance(data, dict) or not data.get("ok"):
        fail(503 if status >= 500 else 400, "item_grant_failed",
             (data or {}).get("error") or (data or {}).get("message") or "Игровой сервер не смог выдать предмет.")

    # Invalidate live inventory cache when delivered directly into inventory
    with _LIVE_INV_LOCK:
        _LIVE_INV_CACHE["at"] = 0.0

    database.audit(
        actor, "admin.item.grant.done", target["id"], reason,
        details={
            "itemId": item_id,
            "itemName": data.get("itemName", item_id),
            "qty": qty,
            "quality": quality,
            "deliveryMode": data.get("deliveryMode", delivery_mode),
            "deliveredNow": bool(data.get("deliveredNow")),
            "grantId": data.get("grantId", ""),
        },
    )
    return data


_DRUG_ID_RE = re.compile(r"^[a-z0-9_]{2,32}\Z")


def _invalidate_live_caches() -> None:
    with _LIVE_INV_LOCK:
        _LIVE_INV_CACHE["at"] = 0.0
    try:
        from .maps import _LIVE_MAP_CACHE, _LIVE_MAP_LOCK
        with _LIVE_MAP_LOCK:
            _LIVE_MAP_CACHE["at"] = 0.0
    except Exception:
        pass


@router.get("/api/v6/admin/players/{identifier}/narcotics")
def admin_player_narcotics_status(request: Request, identifier: str, response: Response):
    """Статус активного трипа, толерантности и полный каталог 12 эликсиров с игрового сервера R129."""
    current_user(request, "players.view")
    response.headers["Cache-Control"] = "private, no-store"
    with request.app.state.database.transaction() as db:
        target = _resolve_target(db, identifier)
    mc_uuid = _watch_uuid(target.get("minecraft_uuid"))
    qs = "/internal/admin/narcotics/status" + (f"?uuid={mc_uuid}" if mc_uuid else "")
    status, data = _server_watchlist_request("GET", qs)
    if status != 200 or not isinstance(data, dict) or not data.get("ok"):
        return {
            "ok": True,
            "available": False,
            "linked": bool(mc_uuid),
            "reason": "Игровой сервер Fabric R129 сейчас недоступен.",
            "status": None,
            "catalog": [],
        }
    return {
        "ok": True,
        "available": True,
        "linked": bool(mc_uuid),
        "player": {
            "id": str(target.get("id") or ""),
            "minecraftUuid": mc_uuid or "",
            "minecraftName": str(target.get("minecraft_name") or target.get("name") or ""),
        },
        "status": data.get("status") or {},
        "catalog": data.get("catalog") if isinstance(data.get("catalog"), list) else [],
    }


@router.post("/api/v6/admin/players/{identifier}/narcotics/apply")
async def admin_player_narcotics_apply(request: Request, identifier: str, response: Response):
    """Наложить эффект выбранного эликсира на онлайн-игрока (с чистотой и длительностью)."""
    actor = current_user(request, "players.moderate", fresh=True)
    if RANK.get(actor.get("role", ""), 0) < RANK["admin"]:
        fail(403, "forbidden", "Недостаточно прав для наложения эффектов эликсиров.")
    response.headers["Cache-Control"] = "private, no-store"
    body = await request.json()
    if not isinstance(body, dict):
        fail(400, "invalid_body", "Неверный формат запроса.")
    drug_id = str(body.get("drugId") or "").strip().lower()
    if not _DRUG_ID_RE.fullmatch(drug_id):
        fail(400, "invalid_drug", "Выберите корректный эликсир.")
    duration_sec = body.get("durationSec", 0)
    if isinstance(duration_sec, bool) or not isinstance(duration_sec, int) or not 0 <= duration_sec <= 300:
        fail(400, "invalid_duration", "Длительность: 0 (авто по чистоте) или от 1 до 300 секунд.")
    quality = body.get("quality", 100)
    if isinstance(quality, bool) or not isinstance(quality, int) or not 1 <= quality <= 100:
        fail(400, "invalid_quality", "Чистота должна быть от 1 до 100%.")
    reason = str(body.get("reason") or "").strip()
    if not 3 <= len(reason) <= 200 or any(ord(c) < 32 for c in reason):
        fail(400, "invalid_reason", "Укажите причину (3–200 символов).")

    database = request.app.state.database
    with database.transaction() as db:
        target = _resolve_target(db, identifier)
    mc_uuid = _watch_uuid(target.get("minecraft_uuid"))
    if not mc_uuid:
        fail(409, "not_linked", "У аккаунта не привязан игровой UUID Minecraft.")

    database.audit(
        actor, "admin.narcotics.apply.request", target["id"], reason,
        details={"drugId": drug_id, "durationSec": duration_sec, "quality": quality},
    )
    status, data = _server_watchlist_request(
        "POST",
        "/internal/admin/narcotics/apply",
        {
            "playerUuid": mc_uuid,
            "drugId": drug_id,
            "durationSec": duration_sec,
            "quality": quality,
            "actor": actor["name"],
            "reason": reason,
        },
    )
    if status == 404:
        fail(409, "player_offline", (data or {}).get("message") or "Игрок сейчас не в сети — наложить эффект можно только онлайн.")
    if status != 200 or not isinstance(data, dict) or not data.get("ok"):
        fail(503 if status >= 500 else 400, "narcotics_apply_failed", (data or {}).get("message") or "Не удалось наложить эффект.")
    _invalidate_live_caches()
    database.audit(
        actor, "admin.narcotics.apply.done", target["id"], reason,
        details={"drugId": drug_id, "durationSec": duration_sec, "quality": quality, "message": data.get("message", "")},
    )
    return data


@router.post("/api/v6/admin/players/{identifier}/narcotics/clear")
async def admin_player_narcotics_clear(request: Request, identifier: str, response: Response):
    """Снять активный наркотический эффект (не трогая маяки и золотые яблоки) или провести полный детокс."""
    actor = current_user(request, "players.moderate", fresh=True)
    if RANK.get(actor.get("role", ""), 0) < RANK["admin"]:
        fail(403, "forbidden", "Недостаточно прав для снятия эффектов эликсиров.")
    response.headers["Cache-Control"] = "private, no-store"
    body = await request.json()
    if not isinstance(body, dict):
        fail(400, "invalid_body", "Неверный формат запроса.")
    full_detox = bool(body.get("fullDetox", False))
    reason = str(body.get("reason") or "").strip()
    if not 3 <= len(reason) <= 200 or any(ord(c) < 32 for c in reason):
        fail(400, "invalid_reason", "Укажите причину (3–200 символов).")

    database = request.app.state.database
    with database.transaction() as db:
        target = _resolve_target(db, identifier)
    mc_uuid = _watch_uuid(target.get("minecraft_uuid"))
    if not mc_uuid:
        fail(409, "not_linked", "У аккаунта не привязан игровой UUID Minecraft.")

    database.audit(
        actor, "admin.narcotics.clear.request", target["id"], reason,
        details={"fullDetox": full_detox},
    )
    status, data = _server_watchlist_request(
        "POST",
        "/internal/admin/narcotics/clear",
        {"playerUuid": mc_uuid, "fullDetox": full_detox, "actor": actor["name"], "reason": reason},
    )
    if status == 404:
        fail(409, "player_offline", (data or {}).get("message") or "Игрок сейчас не в сети.")
    if status != 200 or not isinstance(data, dict) or not data.get("ok"):
        fail(503 if status >= 500 else 400, "narcotics_clear_failed", (data or {}).get("message") or "Не удалось снять эффекты.")
    _invalidate_live_caches()
    database.audit(
        actor, "admin.narcotics.clear.done", target["id"], reason,
        details={"fullDetox": full_detox, "message": data.get("message", "")},
    )
    return data


@router.post("/api/v6/admin/players/{identifier}/narcotics/give")
async def admin_player_narcotics_give(request: Request, identifier: str, response: Response):
    """Выдать игроку конкретный эликсир с выбранной чистотой в инвентарь или в Лавку."""
    actor = current_user(request, "inventory.manage", fresh=True)
    if RANK.get(actor.get("role", ""), 0) < RANK["admin"]:
        fail(403, "forbidden", "Недостаточно прав для выдачи эликсиров.")
    response.headers["Cache-Control"] = "private, no-store"
    body = await request.json()
    if not isinstance(body, dict):
        fail(400, "invalid_body", "Неверный формат запроса.")
    drug_id = str(body.get("drugId") or "").strip().lower()
    if not _DRUG_ID_RE.fullmatch(drug_id):
        fail(400, "invalid_drug", "Выберите корректный эликсир.")
    qty = body.get("qty", 1)
    if isinstance(qty, bool) or not isinstance(qty, int) or not 1 <= qty <= 64:
        fail(400, "invalid_qty", "Количество должно быть от 1 до 64.")
    quality = body.get("quality", 100)
    if isinstance(quality, bool) or not isinstance(quality, int) or not 1 <= quality <= 100:
        fail(400, "invalid_quality", "Чистота должна быть от 1 до 100%.")
    delivery_mode = str(body.get("deliveryMode") or "inventory").strip().lower()
    if delivery_mode not in {"inventory", "lavka"}:
        fail(400, "invalid_mode", "Выберите способ доставки: inventory или lavka.")
    offline_fallback = str(body.get("offlineFallback") or "auto_on_join").strip().lower()
    if offline_fallback not in {"auto_on_join", "lavka"}:
        offline_fallback = "auto_on_join"
    reason = str(body.get("reason") or "").strip()
    if not 3 <= len(reason) <= 200 or any(ord(c) < 32 for c in reason):
        fail(400, "invalid_reason", "Укажите причину (3–200 символов).")

    database = request.app.state.database
    with database.transaction() as db:
        target = _resolve_target(db, identifier)
    mc_uuid = _watch_uuid(target.get("minecraft_uuid"))
    mc_name = str(target.get("minecraft_name") or target.get("name") or "").strip()
    if not mc_uuid:
        fail(409, "not_linked", "У аккаунта не привязан игровой UUID Minecraft.")

    item_id = f"copimine:narcotic_{drug_id}"
    database.audit(
        actor, "admin.narcotics.give.request", target["id"], reason,
        details={"drugId": drug_id, "itemId": item_id, "qty": qty, "quality": quality, "deliveryMode": delivery_mode, "player": mc_name},
    )
    status, data = _server_watchlist_request(
        "POST",
        "/internal/admin/items/grant",
        {
            "playerUuid": mc_uuid,
            "playerName": mc_name,
            "itemId": item_id,
            "qty": qty,
            "quality": quality,
            "deliveryMode": delivery_mode,
            "offlineFallback": offline_fallback,
            "actor": actor["name"],
            "reason": reason,
        },
    )
    if status != 200 or not isinstance(data, dict) or not data.get("ok"):
        fail(503 if status >= 500 else 400, "narcotics_give_failed",
             (data or {}).get("error") or (data or {}).get("message") or "Игровой сервер не смог выдать эликсир.")
    _invalidate_live_caches()
    database.audit(
        actor, "admin.narcotics.give.done", target["id"], reason,
        details={
            "drugId": drug_id,
            "itemName": data.get("itemName", item_id),
            "qty": qty,
            "quality": quality,
            "deliveryMode": data.get("deliveryMode", delivery_mode),
            "deliveredNow": bool(data.get("deliveredNow")),
        },
    )
    return data


@router.get("/api/v6/admin/players/{identifier}/dossier")
@router.get("/api/v6/admin/players/{identifier}/moderation")
def player_dossier(request: Request, identifier: str, response: Response, q: str = "", kind: str = "all", limit: int = 200):
    response.headers["Cache-Control"] = "private, no-store"
    data = _build_dossier(request, identifier, q=q, kind=kind, limit=limit)
    if data["permissions"]["isAdmin"] and data["permissions"]["canLogs"]:
        data["serverWatch"] = _watch_for_player(data["player"].get("minecraftUuid"))
    return data


@router.get("/api/v6/admin/players/{identifier}/anticheat-attempts")
def anticheat_attempts(request: Request, identifier: str, response: Response, limit: int = 100, offset: int = 0):
    actor = current_user(request, "logs.view")
    if RANK.get(actor.get("role", ""), 0) < RANK["admin"]:
        fail(403, "forbidden", "Недостаточно прав.")
    response.headers["Cache-Control"] = "private, no-store"
    with request.app.state.database.transaction() as db:
        target = _resolve_target(db, identifier)
        reports = list_reports(db, str(target["id"]), is_admin=True, game_only=bool(target.get("game_only")), limit=max(1,min(limit,100)), offset=max(0,min(offset,100000)))
    return {"ok":True, "anticheatAttempts":reports}

@router.get("/api/v6/admin/players/{identifier}/dossier/export")
def export_player_dossier(request: Request, identifier: str):
    actor = current_user(request, "logs.view")
    data = _build_dossier(request, identifier, limit=500)
    request.app.state.database.audit(actor, "admin.dossier.export", data["player"]["id"], details={"name": data["player"]["name"]})
    safe_name = re.sub(r"[^A-Za-z0-9_.-]+", "_", data["player"]["minecraftName"] or data["player"]["name"])[:40]
    body = json.dumps(data, ensure_ascii=False, indent=2)
    return Response(
        content=body,
        media_type="application/json; charset=utf-8",
        headers={
            "Content-Disposition": f'attachment; filename="copimine-dossier-{safe_name}.json"',
            "Cache-Control": "private, no-store",
        },
    )


# ==================== R130 LIVE SLOT EDIT, GRANT HISTORY/CANCEL, NARCOTICS LIVE & ALERTS CENTER ====================

_ALERTS_LOCK = __import__("threading").Lock()
_ALERTS_CACHE = {"at": 0.0, "data": None}


@router.post("/api/v6/admin/players/{identifier}/inventory/slot")
async def admin_edit_player_inventory_slot(request: Request, identifier: str, response: Response):
    """Удаление или изменение количества предмета в конкретном слоте онлайн-инвентаря / эндер-сундука."""
    actor = current_user(request, "inventory.manage", fresh=True)
    if RANK.get(actor.get("role", ""), 0) < RANK["admin"]:
        fail(403, "forbidden", "Недостаточно прав для редактирования инвентаря.")
    response.headers["Cache-Control"] = "private, no-store"
    body = await request.json()
    if not isinstance(body, dict):
        fail(400, "invalid_body", "Неверный формат запроса.")
    container = str(body.get("container") or "inventory").strip().lower()
    if container not in {"inventory", "ender"}:
        fail(400, "invalid_container", "Контейнер должен быть inventory или ender.")
    slot = body.get("slot")
    max_slot = 26 if container == "ender" else 40
    if isinstance(slot, bool) or not isinstance(slot, int) or not 0 <= slot <= max_slot:
        fail(400, "invalid_slot", f"Индекс слота должен быть от 0 до {max_slot}.")
    action = str(body.get("action") or "clear").strip().lower()
    if action not in {"clear", "set_qty"}:
        fail(400, "invalid_action", "Действие должно быть clear или set_qty.")
    qty = body.get("qty", 1)
    if action == "set_qty" and (isinstance(qty, bool) or not isinstance(qty, int) or not 1 <= qty <= 64):
        fail(400, "invalid_qty", "Количество должно быть от 1 до 64.")
    reason = str(body.get("reason") or "").strip()
    if not 3 <= len(reason) <= 200 or any(ord(c) < 32 for c in reason):
        fail(400, "invalid_reason", "Укажите причину изменения слота (3–200 символов).")

    database = request.app.state.database
    with database.transaction() as db:
        target = _resolve_target(db, identifier)
    if not target.get("game_only") and str(target.get("id")) != str(actor.get("id")):
        check_hierarchy(actor, target)
    mc_uuid = _watch_uuid(target.get("minecraft_uuid"))
    if not mc_uuid:
        fail(409, "not_linked", "У аккаунта не привязан игровой UUID Minecraft.")

    database.audit(
        actor, "admin.inventory.slot.request", target["id"], reason,
        details={"container": container, "slot": slot, "action": action, "qty": qty},
    )
    status, data = _server_watchlist_request(
        "POST",
        "/internal/admin/inventory/slot",
        {
            "playerUuid": mc_uuid,
            "container": container,
            "slot": slot,
            "action": action,
            "qty": qty if action == "set_qty" else 0,
            "actor": actor["name"],
            "reason": reason,
        },
    )
    if status == 404:
        fail(409, "player_offline", (data or {}).get("message") or "Игрок сейчас не в сети.")
    if status == 409:
        fail(409, "slot_empty", (data or {}).get("message") or "Выбранный слот уже пуст.")
    if status != 200 or not isinstance(data, dict) or not data.get("ok"):
        fail(503 if status >= 500 else 400, "slot_edit_failed", (data or {}).get("message") or "Игровой сервер не изменил слот.")

    _invalidate_live_caches()
    database.audit(
        actor, "admin.inventory.slot.done", target["id"], reason,
        details={
            "container": container,
            "slot": slot,
            "action": action,
            "previousItem": data.get("previousItem", ""),
            "previousQty": data.get("previousQty", 0),
            "newQty": data.get("newQty", 0),
        },
    )
    return data


@router.get("/api/v6/admin/players/{identifier}/grants")
def admin_player_grants(request: Request, identifier: str, response: Response):
    """История всех административных выдач предметов (PENDING / DELIVERED / CANCELLED) игрока."""
    current_user(request, "players.view")
    response.headers["Cache-Control"] = "private, no-store"
    database = request.app.state.database
    with database.transaction() as db:
        target = _resolve_target(db, identifier)
        mc_uuid = _watch_uuid(target.get("minecraft_uuid"))
        if not mc_uuid:
            return {"ok": True, "linked": False, "grants": []}
        tbl = "cm_admin_item_grants" if database.sqlite else "copimine.cm_admin_item_grants"
        rows = _safe_query(
            db,
            f"SELECT grant_id, player_uuid, player_name, item_id, qty, delivery_mode, status, actor, reason, created_at, updated_at "
            f"FROM {tbl} WHERE player_uuid=%s ORDER BY created_at DESC LIMIT 80",
            (mc_uuid,),
        )
    grants = [
        {
            "grantId": str(r.get("grant_id") or ""),
            "itemId": str(r.get("item_id") or ""),
            "qty": int(r.get("qty") or 1),
            "deliveryMode": str(r.get("delivery_mode") or "LAVKA"),
            "status": str(r.get("status") or "PENDING"),
            "actor": str(r.get("actor") or ""),
            "reason": str(r.get("reason") or ""),
            "createdAt": _ts_ms(r.get("created_at")),
            "updatedAt": _ts_ms(r.get("updated_at")),
        }
        for r in rows
    ]
    return {"ok": True, "linked": True, "grants": grants}


@router.post("/api/v6/admin/players/{identifier}/grants/{grant_id}/cancel")
async def admin_cancel_player_grant(request: Request, identifier: str, grant_id: str, response: Response):
    """Отмена ожидающей (PENDING) выдачи в Лавке или очереди при входе."""
    actor = current_user(request, "inventory.manage", fresh=True)
    if RANK.get(actor.get("role", ""), 0) < RANK["admin"]:
        fail(403, "forbidden", "Недостаточно прав для отмены выдачи.")
    response.headers["Cache-Control"] = "private, no-store"
    body = await request.json()
    if not isinstance(body, dict):
        fail(400, "invalid_body", "Неверный формат запроса.")
    reason = str(body.get("reason") or "").strip()
    if not 3 <= len(reason) <= 200 or any(ord(c) < 32 for c in reason):
        fail(400, "invalid_reason", "Укажите причину отмены выдачи (3–200 символов).")
    gid = str(grant_id or "").strip()
    if not re.fullmatch(r"[A-Za-z0-9_-]{4,80}", gid):
        fail(400, "invalid_grant_id", "Некорректный ID выдачи.")

    database = request.app.state.database
    now_ms = int(time.time() * 1000)
    with database.transaction() as db:
        target = _resolve_target(db, identifier)
        mc_uuid = _watch_uuid(target.get("minecraft_uuid"))
        if not mc_uuid:
            fail(409, "not_linked", "У аккаунта не привязан игровой UUID.")
        tbl = "cm_admin_item_grants" if database.sqlite else "copimine.cm_admin_item_grants"
        existing = _safe_query(
            db,
            f"SELECT grant_id, item_id, qty, status FROM {tbl} WHERE grant_id=%s AND player_uuid=%s LIMIT 1",
            (gid, mc_uuid),
        )
        if not existing:
            fail(404, "grant_not_found", "Запись выдачи не найдена.")
        if str(existing[0].get("status") or "").upper() != "PENDING":
            fail(409, "grant_not_pending", "Можно отменить только ожидающую выдачу (PENDING).")
        db.execute(
            f"UPDATE {tbl} SET status='CANCELLED', updated_at=%s WHERE grant_id=%s AND player_uuid=%s AND status='PENDING'",
            (now_ms, gid, mc_uuid),
        )
    database.audit(
        actor, "admin.item.grant.cancelled", target["id"], reason,
        details={"grantId": gid, "itemId": existing[0].get("item_id"), "qty": existing[0].get("qty")},
    )
    return {"ok": True, "grantId": gid, "status": "CANCELLED", "message": "Ожидающая выдача отменена."}


@router.get("/api/v6/admin/narcotics/live")
def admin_narcotics_live(request: Request, response: Response):
    """Список всех игроков онлайн под эффектами веществ + каталог 12 эликсиров R130."""
    current_user(request, "players.view")
    response.headers["Cache-Control"] = "private, no-store"
    status, data = _server_watchlist_request("GET", "/internal/admin/narcotics/active")
    if status != 200 or not isinstance(data, dict) or not data.get("ok"):
        return {
            "ok": True,
            "available": False,
            "onlineCount": 0,
            "activeCount": 0,
            "active": [],
            "catalog": [],
            "reason": "Игровой сервер Fabric R130 сейчас недоступен.",
        }
    active = data.get("active") if isinstance(data.get("active"), list) else []
    uuids = [str(p.get("uuid") or "") for p in active if p.get("uuid")]
    site_by_uuid: dict[str, str] = {}
    if uuids:
        try:
            with request.app.state.database.transaction() as db:
                ph = ",".join(["%s"] * len(uuids))
                for row in db.execute(
                    f"SELECT id, minecraft_uuid FROM cm_site_users WHERE minecraft_uuid IN ({ph})",
                    tuple(uuids),
                ).fetchall():
                    drow = dict(row)
                    site_by_uuid[str(drow.get("minecraft_uuid") or "")] = str(drow.get("id") or "")
        except Exception:
            pass
    enriched = []
    for row in active:
        item = dict(row)
        u = str(item.get("uuid") or "")
        item["siteUserId"] = site_by_uuid.get(u, u)
        enriched.append(item)
    return {
        "ok": True,
        "available": True,
        "release": data.get("release", "R130"),
        "onlineCount": int(data.get("onlineCount") or 0),
        "activeCount": len(enriched),
        "active": enriched,
        "catalog": data.get("catalog") if isinstance(data.get("catalog"), list) else [],
    }


@router.post("/api/v6/admin/narcotics/clear-all")
async def admin_narcotics_clear_all(request: Request, response: Response):
    """Глобальный детокс: снять активные эффекты эликсиров со всех игроков онлайн."""
    actor = current_user(request, "players.moderate", fresh=True)
    if RANK.get(actor.get("role", ""), 0) < RANK["admin"]:
        fail(403, "forbidden", "Недостаточно прав для общего детокса.")
    response.headers["Cache-Control"] = "private, no-store"
    body = await request.json()
    if not isinstance(body, dict) or body.get("confirmed") is not True:
        fail(400, "confirmation_required", "Подтвердите выполнение детокса всем онлайн.")
    reason = str(body.get("reason") or "").strip()
    if not 3 <= len(reason) <= 200 or any(ord(c) < 32 for c in reason):
        fail(400, "invalid_reason", "Укажите причину общего детокса (3–200 символов).")
    full_detox = bool(body.get("fullDetox", True))

    database = request.app.state.database
    database.audit(actor, "admin.narcotics.clear_all.request", "online", reason, details={"fullDetox": full_detox})
    status, data = _server_watchlist_request(
        "POST",
        "/internal/admin/narcotics/clear-all",
        {"fullDetox": full_detox, "actor": actor["name"], "reason": reason},
    )
    if status != 200 or not isinstance(data, dict) or not data.get("ok"):
        fail(503 if status >= 500 else 400, "clear_all_failed", (data or {}).get("message") or "Сервер не выполнил общий детокс.")
    _invalidate_live_caches()
    with _ALERTS_LOCK:
        _ALERTS_CACHE["at"] = 0.0
    database.audit(
        actor, "admin.narcotics.clear_all.done", "online", reason,
        details={"fullDetox": full_detox, "clearedCount": data.get("clearedCount", 0), "onlineCount": data.get("onlineCount", 0)},
    )
    return data


@router.get("/api/v6/admin/alerts/live")
def admin_alerts_live(request: Request, response: Response, fresh: int = 0):
    """Центр живых алертов для #admin/overview: GrimAC, CopiMine AC Risk/Watchlist, всплески грифа и активные трипы."""
    _watch_admin(request)
    response.headers["Cache-Control"] = "private, no-store"
    now = time.monotonic()
    with _ALERTS_LOCK:
        if not fresh and _ALERTS_CACHE["data"] is not None and (now - _ALERTS_CACHE["at"]) < 2.5:
            return _ALERTS_CACHE["data"]

    status, data = _server_watchlist_request("GET", "/internal/admin/alerts/live")
    if status != 200 or not isinstance(data, dict) or not data.get("ok"):
        return {
            "ok": True,
            "available": False,
            "summary": {"grim5m": 0, "realtimeGrimCount": 0, "suppressedFp": 0, "grimHooked": False,
                        "watchlistCount": 0, "highRiskCount": 0, "griefBurstCount": 0, "activeTripCount": 0, "totalAlerts": 0},
            "grim": {"available": False, "realtimeFlags": [], "topChecks5m": []},
            "highRiskPlayers": [],
            "griefAlerts": [],
            "activeTrips": [],
            "recentIncidents": [],
            "reason": "Игровой мост Fabric R130 сейчас недоступен.",
        }

    # Resolve siteUserId for 1-click links into Player Dossier
    uuids: set[str] = set()
    for grp in ("highRiskPlayers", "activeTrips"):
        for r in data.get(grp) or []:
            if r.get("uuid"):
                uuids.add(str(r["uuid"]))
    for r in (data.get("grim") or {}).get("realtimeFlags") or []:
        if r.get("playerUuid"):
            uuids.add(str(r["playerUuid"]))
    for r in data.get("griefAlerts") or []:
        if r.get("actorUuid"):
            uuids.add(str(r["actorUuid"]))

    site_by_uuid: dict[str, str] = {}
    if uuids:
        try:
            with request.app.state.database.transaction() as db:
                ul = list(uuids)
                ph = ",".join(["%s"] * len(ul))
                for row in db.execute(
                    f"SELECT id, minecraft_uuid FROM cm_site_users WHERE minecraft_uuid IN ({ph})",
                    tuple(ul),
                ).fetchall():
                    drow = dict(row)
                    site_by_uuid[str(drow.get("minecraft_uuid") or "")] = str(drow.get("id") or "")
        except Exception:
            pass

    for r in data.get("highRiskPlayers") or []:
        u = str(r.get("uuid") or "")
        r["siteUserId"] = site_by_uuid.get(u, u)
    for r in data.get("activeTrips") or []:
        u = str(r.get("uuid") or "")
        r["siteUserId"] = site_by_uuid.get(u, u)
    for r in (data.get("grim") or {}).get("realtimeFlags") or []:
        u = str(r.get("playerUuid") or "")
        r["siteUserId"] = site_by_uuid.get(u, u)
    for r in data.get("griefAlerts") or []:
        u = str(r.get("actorUuid") or "")
        r["siteUserId"] = site_by_uuid.get(u, u or str(r.get("actorName") or ""))

    payload = {
        "ok": True,
        "available": True,
        "release": data.get("release", "R130"),
        "capturedAtMs": data.get("capturedAtMs") or int(time.time() * 1000),
        "summary": data.get("summary") or {},
        "grim": data.get("grim") or {},
        "highRiskPlayers": data.get("highRiskPlayers") or [],
        "griefAlerts": data.get("griefAlerts") or [],
        "activeTrips": data.get("activeTrips") or [],
        "recentIncidents": data.get("recentIncidents") or [],
    }
    with _ALERTS_LOCK:
        _ALERTS_CACHE["at"] = now
        _ALERTS_CACHE["data"] = payload
    return payload

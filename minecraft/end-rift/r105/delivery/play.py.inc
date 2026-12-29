@router.post("/play")
def launcher_play(request: Request, body: dict):
    import hmac as play_mac
    import secrets as play_random
    import re as play_re
    database = request.app.state.database
    issued = int(time.time())
    with database.transaction() as db:
        session, user = _auth_launcher_session(request, db, issued)
        account = _safe_profile(user, _collect_user_bans(db, user, issued))
    if account["blocked"]:
        fail(403, "play_denied", "Вход ограничен.")
    throttle(database, "lnch-play:" + str(session["id"]), 24, 600)
    active = get_active_releases(database)
    sha = (active.get("mod") or {}).get("sha256", "")
    version = (active.get("launcher") or {}).get("version", "")
    name = account["mcName"] or account["login"]
    if not name or name != body.get("name") or not play_re.fullmatch("[a-zA-Z0-9_]{1,16}", name):
        fail(403, "profile_mismatch", "Проверьте игровой ник в профиле.")
    if body.get("sha") != sha or not play_re.fullmatch("[a-f0-9]{64}", sha) or version != body.get("version") or version != "2.0.14":
        fail(409, "update_required", "Обновите лаунчер и игровую сборку.")
    master = Path("/etc/copimine-play/site.key").read_bytes()
    if len(master) != 32:
        fail(503, "play_unavailable", "Повторите вход позже.")
    ticket = str(issued) + "." + play_random.token_hex(16)
    msg = f"play1|{name}|{version}|{sha}|{ticket}".encode("utf-8")
    launch = ticket + "." + play_mac.digest(master, msg, "sha256").hex()
    return JSONResponse({"ok": True, "launch": launch}, headers={"Cache-Control": "no-store, private"})

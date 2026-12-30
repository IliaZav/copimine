"""Automated R124 website backend test suite against real SQLite schema (launcher 2.0.20 activation fix, registration availability & pre-validation, instant outbox kick, live AC admin endpoints)."""
from pathlib import Path
import shutil
import sqlite3
import sys
import tempfile
import time
import uuid

ROOT = Path(r"D:\Desktop\Copimine\event-2612\r124\site")
FULL_R123_BE = Path(r"D:\Desktop\Copimine\dot-site-r123-build\backend")
BASELINE_BE = ROOT / "baseline" / "opt" / "copimine-site" / "backend"
EDITED_BE = ROOT / "backend"

with tempfile.TemporaryDirectory() as tmp:
    pkg = Path(tmp) / "backend"
    shutil.copytree(FULL_R123_BE, pkg)
    for py_file in BASELINE_BE.glob("*.py"):
        shutil.copy2(py_file, pkg / py_file.name)
    for py_file in EDITED_BE.glob("*.py"):
        shutil.copy2(py_file, pkg / py_file.name)

    sys.path.insert(0, tmp)
    from backend import launcher as L
    from backend import mail as M
    from backend import anticheat_appeals as A
    from backend import game_identity as GI
    from backend.db import Database, SCHEMA
    from fastapi import FastAPI, Request
    from fastapi.testclient import TestClient

    # 1. Test launcher._version_tuple fix for 2.0.20 auto-activation!
    assert L._version_tuple("2.0.18") == (2, 0, 18)
    assert L._version_tuple("2.0.19") == (2, 0, 19)
    assert L._version_tuple("2.0.20") == (2, 0, 20)
    assert L._version_tuple("2.0.20-revision") == (2, 0, 20)
    assert L._version_tuple("2.0.20") >= (2, 0, 19), "2.0.20 MUST support auto-activation!"
    assert L._version_tuple("2.0.18") < (2, 0, 19), "2.0.18 MUST be rejected for auto-activation!"
    assert L._version_tuple("2.0.20") >= (2, 0, 18), "2.0.20 MUST pass strict security report check!"

    l_src = (EDITED_BE / "launcher.py").read_text(encoding="utf-8")
    assert '!= "2.0.19"' not in l_src, "Buggy != 2.0.19 still present in launcher.py!"
    assert '== "2.0.18"' not in l_src, "Buggy == 2.0.18 still present in launcher.py!"
    print("CHECK_1_LAUNCHER_VERSION_TUPLE PASS")

    # 2. Spin up REAL SQLite DB with full prod SCHEMA
    db_file = Path(tmp) / "test.db"
    db = Database("sqlite:///" + str(db_file))
    conn = sqlite3.connect(str(db_file))
    conn.executescript(SCHEMA)
    conn.executescript("""
        CREATE TABLE IF NOT EXISTS cm_launcher_events (
            id TEXT PRIMARY KEY,
            event_type TEXT,
            mc_name TEXT,
            launcher_version TEXT,
            mod_version TEXT,
            details_json TEXT,
            created_s INTEGER
        );
    """)
    now = int(time.time())
    conn.execute(
        "INSERT INTO cm_site_users(id,name,name_norm,display_name,password_hash,role,minecraft_name,minecraft_uuid,created_s,updated_s) VALUES(?,?,?,?,?,?,?,?,?,?)",
        ("u1", "ExistingLogin", "existinglogin", "ExistingLogin", "h", "player", "Alvarez_227", str(uuid.uuid4()), now, now),
    )
    conn.execute(
        "INSERT INTO cm_site_users(id,name,name_norm,display_name,password_hash,role,minecraft_name,minecraft_uuid,created_s,updated_s) VALUES(?,?,?,?,?,?,?,?,?,?)",
        ("u2", "SudoLogin", "sudologin", "SudoLogin", "h", "owner", "SudoKillDash9", str(uuid.uuid4()), now, now),
    )
    conn.execute(
        "INSERT INTO cm_launcher_events(id,event_type,mc_name,launcher_version,mod_version,details_json,created_s) VALUES('ev1','anticheat_violation','BadGuy','2.0.20','R124','{}',?)",
        (now - 100,),
    )
    conn.commit()
    conn.close()

    # Stub game_identity._run_helper so unit test doesn't call systemd socket
    GI._run_helper = lambda payload: {"authmeExists": payload.get("mcName", "").lower() == "sudokilldash9", "whitelisted": False}
    # Don't connect to real SMTP inside unit test
    M._kick_outbox_async = lambda database, settings: None

    import os
    os.environ["COPIMINE_GAME_RESERVATIONS_ENABLED"] = "1"
    app = FastAPI()
    app.state.database = db
    app.state.settings = type("S", (), {
        "mail_domain_ready": True, "mail_from": "noreply@copimine.ru",
        "smtp_host": "127.0.0.1", "smtp_port": 25, "smtp_user": "", "smtp_password": "",
        "site_base_url": "https://copimine.ru", "public_url": "https://copimine.ru",
        "secret_key": "r124-test-secret-key-0123456789abcdef", "secret": "r124-test-secret-key-0123456789abcdef",
        "database_url": "sqlite:///" + str(db_file),
        "mail_from_name": "CopiMine", "mail_enabled": True, "public_origin": "https://copimine.ru",
        "secure_cookies": False,
    })()

    @app.middleware("http")
    async def attach_user(request: Request, call_next):
        role = request.headers.get("x-test-role", "")
        request.state.user = {"id": "adm1", "name": "SudoKillDash9", "role": role} if role else None
        request.state.session = {"reauth_s": int(time.time())}
        return await call_next(request)

    app.include_router(M.router)
    app.include_router(A.router)
    app.include_router(A.admin_router)
    A.ensure_schema(db)
    with db.transaction() as cx:
        cx.execute(
            "INSERT INTO cm_anticheat_appeals(id,appeal_code,user_id,player_name,player_uuid,comment,consent_transfer_data,consent_at_s,status,created_at_s) VALUES('ap1','CM-AC-AAA111','u1','Player1','','hi',1,?,'pending',?)",
            (now, now),
        )

    def fake_bridge(path, payload=None, method="POST"):
        if path == "/internal/admin/anticheat-live":
            return 200, {"ok": True, "engineVersion": "R124", "onlineCount": 1, "players": [{"name": "TestP", "riskScore": 12}]}
        if path == "/internal/admin/anticheat-recheck":
            return 200, {"ok": True, "triggered": True, "uuid": payload.get("uuid")}
        return 404, {"ok": False}
    A._bridge_call = fake_bridge

    with TestClient(app) as client:
        # 2a. Availability endpoint checks BOTH username & mcName and NEVER leaks email!
        r1 = client.get("/api/v7/register/availability?username=ExistingLogin&mcName=SudoKillDash9")
        assert r1.status_code == 200, r1.text
        j1 = r1.json()
        assert j1["username"]["available"] is False, j1
        assert j1["mcName"]["available"] is False, j1
        assert "email" not in j1, "Availability must NEVER probe or expose email!"

        r_alv = client.get("/api/v7/register/availability?mcName=Alvarez_227")
        assert r_alv.status_code == 200 and r_alv.json()["mcName"]["available"] is False, r_alv.text

        r2 = client.get("/api/v7/register/availability?username=FreshPlayer99&mcName=FreshPlayer99")
        assert r2.status_code == 200, r2.text
        j2 = r2.json()
        assert j2["username"]["available"] is True, j2
        assert j2["mcName"]["available"] is True, j2

        r3 = client.get("/api/v7/register/availability?username=a&mcName=bad-nick!")
        assert r3.status_code == 200, r3.text
        j3 = r3.json()
        assert j3["username"]["available"] is False, j3
        assert j3["mcName"]["available"] is False, j3
        print("CHECK_2_AVAILABILITY_ENDPOINT PASS")

        # 2b. request-code MUST reject taken mcName BEFORE queueing email (409)!
        r_taken = client.post("/api/v7/request-code", json={
            "purpose": "register",
            "username": "NewLogin123",
            "mcName": "SudoKillDash9",
            "email": "fresh@example.com",
            "password": "StrongPassword123!",
            "terms": True,
            "consent": True,
        })
        assert r_taken.status_code == 409, f"Expected 409 for taken mcName, got {r_taken.status_code}: {r_taken.text}"
        print("CHECK_3_PREVALIDATE_MCNAME_NO_STRANDED_EMAIL PASS")

        # 2c. Valid request-code returns resendAfter=45, ttlSeconds=600; wrong confirm-code shows attemptsLeft!
        r_ok = client.post("/api/v7/request-code", json={
            "purpose": "register",
            "username": "NewLogin123",
            "mcName": "FreshNick123",
            "email": "fresh@example.com",
            "password": "StrongPassword123!",
            "terms": True,
            "consent": True,
        })
        assert r_ok.status_code == 200, r_ok.text
        j_ok = r_ok.json()
        assert j_ok["resendAfter"] == 45 and j_ok["ttlSeconds"] == 600 and j_ok.get("challenge"), j_ok

        r_bad = client.post("/api/v7/confirm-code", json={
            "challenge": j_ok["challenge"],
            "code": "000000",
        })
        assert r_bad.status_code == 400 and "Осталось попыток" in r_bad.text, f"Expected attemptsLeft hint, got {r_bad.status_code}: {r_bad.text}"
        print("CHECK_4_REQUEST_AND_ATTEMPTS_LEFT PASS")

        # 3. Live anti-cheat admin endpoints RBAC & bridge forwarding!
        assert client.get("/api/v6/admin/anticheat/live").status_code == 401
        assert client.get("/api/v6/admin/anticheat/live", headers={"x-test-role": "player"}).status_code == 403
        r_live = client.get("/api/v6/admin/anticheat/live", headers={"x-test-role": "admin"})
        assert r_live.status_code == 200, r_live.text
        j_live = r_live.json()
        assert j_live["server"]["engineVersion"] == "R124", j_live
        assert j_live["pendingAppeals"] == 1, j_live
        assert j_live["launcherFlags24h"] == 1, j_live

        target_id = str(uuid.uuid4())
        assert client.post("/api/v6/admin/anticheat/recheck", json={"uuid": target_id}).status_code == 401
        assert client.post("/api/v6/admin/anticheat/recheck", headers={"x-test-role": "player"}, json={"uuid": target_id}).status_code == 403
        r_rec = client.post("/api/v6/admin/anticheat/recheck", headers={"x-test-role": "admin"}, json={"uuid": target_id})
        assert r_rec.status_code == 200, r_rec.text
        assert r_rec.json()["triggered"] is True
        print("CHECK_5_LIVE_AC_ADMIN_ENDPOINTS PASS")

print("SITE_BACKEND_R124_TESTS PASS")

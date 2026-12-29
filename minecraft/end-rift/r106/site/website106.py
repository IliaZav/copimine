"""Atomic, reversible website update for CopiMine R106:
  1. Updates launcher_play version check from 2.0.14 -> 2.0.15.
  2. Protects Supreme Admins (SudoKillDash9 & Alvarez_227) from web/game bans in domain.py & launcher.py.
  3. Comments out ALL seasonal/holiday themes in domain.py, index.html, launcher-link.html,
     error.html, and pixel-enhance-20261222.js (ZERO code deleted — all original code preserved in comments).
  4. Installs Opt-In Auto-Ban Appeals backend (backend/anticheat_appeals.py registered in backend/app.py)
     and frontend (frontend/assets/ac-appeals-20261229.css + frontend/assets/js/ac-appeals-20261229.js).
"""
from __future__ import annotations

import json
import os
import py_compile
import shutil
import sys
from pathlib import Path

SITE = Path("/opt/copimine-site")
HERE = Path(__file__).resolve().parent

TARGET_FILES = [
    SITE / "backend/launcher.py",
    SITE / "backend/domain.py",
    SITE / "backend/app.py",
    SITE / "frontend/index.html",
    SITE / "frontend/launcher-link.html",
    SITE / "frontend/error.html",
    SITE / "frontend/assets/js/pixel-enhance-20261222.js",
]

NEW_FILES = [
    (HERE / "anticheat_appeals.py", SITE / "backend/anticheat_appeals.py", 0o640, "root:copimine"),
    (HERE / "ac-appeals-20261229.css", SITE / "frontend/assets/ac-appeals-20261229.css", 0o644, "copimine-site:copimine"),
    (HERE / "ac-appeals-20261229.js", SITE / "frontend/assets/js/ac-appeals-20261229.js", 0o644, "copimine-site:copimine"),
]


def _replace_once(text: str, old: str, new: str, label: str) -> str:
    if new in text:
        return text
    if old not in text:
        raise AssertionError(f"Expected snippet missing for {label}: {old[:120]!r}")
    assert text.count(old) == 1, f"Ambiguous snippet for {label}: count={text.count(old)}"
    return text.replace(old, new, 1)


def patch_launcher_py(text: str) -> str:
    # 1. Bump launcher_play required version 2.0.14 -> 2.0.15
    text = _replace_once(
        text,
        'version != "2.0.14":',
        'version != "2.0.15":',
        "launcher_play version",
    )
    # 2. Supreme Admin unbannable helper + guard in _collect_user_bans and record_game_ban
    helper_marker = "_R106_SUPREME_NAMES"
    if helper_marker not in text:
        text = _replace_once(
            text,
            "def _collect_user_bans(db, user_row, now_s: int | None = None) -> list[dict]:",
            (
                '_R106_SUPREME_NAMES = frozenset({"sudokilldash9", "alvarez_227"})\n'
                '_R106_SUPREME_UUIDS = frozenset({"c88df564-4edb-3c73-89cc-842f480e454d", "39b7b919-c93e-310f-ae41-177d9536d862"})\n\n'
                'def _is_supreme_admin_identity(name: str = "", uuid_s: str = "", login: str = "") -> bool:\n'
                '    if uuid_s and uuid_s.strip().lower() in _R106_SUPREME_UUIDS:\n'
                '        return True\n'
                '    for cand in (name, login):\n'
                '        if cand and cand.strip().lower() in _R106_SUPREME_NAMES:\n'
                '            return True\n'
                '    return False\n\n\n'
                'def _collect_user_bans(db, user_row, now_s: int | None = None) -> list[dict]:'
            ),
            "launcher.py supreme helper",
        )
    text = _replace_once(
        text,
        '    uname = str(user_row["name"] or "")\n    bans: list[dict] = []',
        (
            '    uname = str(user_row["name"] or "")\n'
            '    if _is_supreme_admin_identity(mc_name, mc_uuid, uname):\n'
            '        return []\n'
            '    bans: list[dict] = []'
        ),
        "launcher.py _collect_user_bans supreme guard",
    )
    text = _replace_once(
        text,
        'def record_game_ban(database, *, target_uuid: str = "", target_name: str = "", reason: str = "", actor: str = "admin", expires_s: int = 0) -> None:\n    now_s = int(time.time())',
        (
            'def record_game_ban(database, *, target_uuid: str = "", target_name: str = "", reason: str = "", actor: str = "admin", expires_s: int = 0) -> None:\n'
            '    if _is_supreme_admin_identity(target_name, target_uuid):\n'
            '        return\n'
            '    now_s = int(time.time())'
        ),
        "launcher.py record_game_ban supreme guard",
    )
    return text


def patch_domain_py(text: str) -> str:
    # 1. Disable ALL seasonal/holiday styling (preserve original code in comments!)
    old_read_styling = '''def read_styling(database):
    raw = database.setting("site_styling", DEFAULT_STYLING)
    if not isinstance(raw, dict):
        return {**DEFAULT_STYLING, "holidaySchedules": _normalize_holiday_schedules({})}
    intensity = raw.get("snowIntensity", "normal")
    if intensity not in ("light", "normal", "heavy"):
        intensity = "normal"
    mode = str(raw.get("seasonMode", "auto"))
    if mode not in SEASON_MODES:
        mode = "auto"
    return {
        "holidayEnabled": bool(raw.get("holidayEnabled", True)),
        "seasonMode": mode,
        "snowflakes": bool(raw.get("snowflakes", True)),
        "snowIntensity": intensity,
        "santaHat": bool(raw.get("santaHat", True)),
        "snowCap": bool(raw.get("snowCap", False)),
        "garland": bool(raw.get("garland", True)),
        "holidaySchedules": _normalize_holiday_schedules(raw.get("holidaySchedules")),
    }'''

    new_read_styling = '''def read_styling(database):
    # DISABLED seasonal/holiday themes per R106 (original implementation preserved in comments):
    # raw = database.setting("site_styling", DEFAULT_STYLING)
    # if not isinstance(raw, dict):
    #     return {**DEFAULT_STYLING, "holidaySchedules": _normalize_holiday_schedules({})}
    # intensity = raw.get("snowIntensity", "normal")
    # if intensity not in ("light", "normal", "heavy"):
    #     intensity = "normal"
    # mode = str(raw.get("seasonMode", "auto"))
    # if mode not in SEASON_MODES:
    #     mode = "auto"
    # return {
    #     "holidayEnabled": bool(raw.get("holidayEnabled", True)),
    #     "seasonMode": mode,
    #     "snowflakes": bool(raw.get("snowflakes", True)),
    #     "snowIntensity": intensity,
    #     "santaHat": bool(raw.get("santaHat", True)),
    #     "snowCap": bool(raw.get("snowCap", False)),
    #     "garland": bool(raw.get("garland", True)),
    #     "holidaySchedules": _normalize_holiday_schedules(raw.get("holidaySchedules")),
    # }
    return {
        "holidayEnabled": False,
        "seasonMode": "off",
        "snowflakes": False,
        "snowIntensity": "light",
        "santaHat": False,
        "snowCap": False,
        "garland": False,
        "holidaySchedules": {},
    }'''
    text = _replace_once(text, old_read_styling, new_read_styling, "domain.py read_styling")

    # 2. Protect Supreme Admins (SudoKillDash9 & Alvarez_227) in web_ban
    old_web_ban = '''    target = target_user(request.app.state.database, data.get("id", ""))
    check_hierarchy(actor, target)
    reason = safe_reason(data.get("reason"))
    blocked = data.get("blocked") is True'''

    new_web_ban = '''    target = target_user(request.app.state.database, data.get("id", ""))
    check_hierarchy(actor, target)
    reason = safe_reason(data.get("reason"))
    blocked = data.get("blocked") is True
    _sup_names = {"sudokilldash9", "alvarez_227"}
    _sup_uuids = {"c88df564-4edb-3c73-89cc-842f480e454d", "39b7b919-c93e-310f-ae41-177d9536d862"}
    if blocked and (
        str(target.get("name") or "").strip().lower() in _sup_names
        or str(target.get("minecraft_name") or "").strip().lower() in _sup_names
        or str(target.get("minecraft_uuid") or "").strip().lower() in _sup_uuids
    ):
        fail(403, "supreme_admin_protected", "Высшего администратора CopiMine невозможно заблокировать.")'''
    text = _replace_once(text, old_web_ban, new_web_ban, "domain.py web_ban supreme guard")
    return text


def patch_app_py(text: str) -> str:
    text = _replace_once(
        text,
        "from . import launcher_crashes",
        "from . import launcher_crashes\nfrom . import anticheat_appeals",
        "app.py import anticheat_appeals",
    )
    text = _replace_once(
        text,
        "    app.include_router(launcher_crashes.admin_router)",
        (
            "    app.include_router(launcher_crashes.admin_router)\n"
            "    app.include_router(anticheat_appeals.router)\n"
            "    app.include_router(anticheat_appeals.admin_router)"
        ),
        "app.py include anticheat_appeals routers",
    )
    return text


def patch_index_html(text: str) -> str:
    # Comment out seasonal CSS/JS tags (preserve original code in HTML comments!)
    text = _replace_once(
        text,
        '<link rel="stylesheet" href="/assets/seasons-20261221.css?v=v2-20261222"><script defer src="/assets/js/seasons-20261221.js?v=v2b-20261222"></script>',
        '<!-- DISABLED seasonal themes (preserved in comments): <link rel="stylesheet" href="/assets/seasons-20261221.css?v=v2-20261222"><script defer src="/assets/js/seasons-20261221.js?v=v2b-20261222"></script> -->',
        "index.html seasons-20261221",
    )
    text = _replace_once(
        text,
        '<link rel="stylesheet" href="/assets/seasonal-themes-20261222.css?v=btn20261224c"><script defer src="/assets/js/seasonal-world-20261222.js?v=nano20261224"></script>',
        '<!-- DISABLED seasonal themes (preserved in comments): <link rel="stylesheet" href="/assets/seasonal-themes-20261222.css?v=btn20261224c"><script defer src="/assets/js/seasonal-world-20261222.js?v=nano20261224"></script> -->',
        "index.html seasonal-themes-20261222",
    )
    # Include opt-in auto-ban appeals CSS/JS right before </body>
    appeal_tags = (
        '<link rel="stylesheet" href="/assets/ac-appeals-20261229.css?v=r106">\n'
        '<script defer src="/assets/js/ac-appeals-20261229.js?v=r106"></script>\n'
        '</body>'
    )
    text = _replace_once(text, "</body>", appeal_tags, "index.html appeals widget")
    return text


def patch_launcher_link_html(text: str) -> str:
    text = _replace_once(
        text,
        '<link rel="stylesheet" href="/assets/seasons-20261221.css?v=v2-20261222">',
        '<!-- DISABLED seasonal themes: <link rel="stylesheet" href="/assets/seasons-20261221.css?v=v2-20261222"> -->',
        "launcher-link.html seasons css",
    )
    text = _replace_once(
        text,
        '<link rel="stylesheet" href="/assets/seasonal-themes-20261222.css?v=btn20261224c">\n<script defer src="/assets/js/seasonal-world-20261222.js?v=nano20261224"></script>',
        '<!-- DISABLED seasonal themes:\n<link rel="stylesheet" href="/assets/seasonal-themes-20261222.css?v=btn20261224c">\n<script defer src="/assets/js/seasonal-world-20261222.js?v=nano20261224"></script>\n-->',
        "launcher-link.html seasonal-themes",
    )
    return text


def patch_error_html(text: str) -> str:
    text = _replace_once(
        text,
        ".err-top::after{content:\"\";position:absolute;left:0;right:0;bottom:-14px;height:16px;background:var(--cm-trim-url,url('/assets/px-20261222/seasonal/trim-snow.png?v=fix-20261224b')) repeat-x top left;background-size:64px 16px;image-rendering:pixelated;pointer-events:none}",
        "/* DISABLED seasonal snow trim (preserved in comments): .err-top::after{content:\"\";position:absolute;left:0;right:0;bottom:-14px;height:16px;background:var(--cm-trim-url,url('/assets/px-20261222/seasonal/trim-snow.png?v=fix-20261224b')) repeat-x top left;background-size:64px 16px;image-rendering:pixelated;pointer-events:none} */",
        "error.html trim-snow",
    )
    text = _replace_once(
        text,
        '<link rel="stylesheet" href="/assets/seasonal-themes-20261222.css?v=cleanpx-20261224d"><script defer src="/assets/js/seasonal-world-20261222.js?v=cleanpx-20261224d"></script></head>',
        '<!-- DISABLED seasonal themes: <link rel="stylesheet" href="/assets/seasonal-themes-20261222.css?v=cleanpx-20261224d"><script defer src="/assets/js/seasonal-world-20261222.js?v=cleanpx-20261224d"></script> --></head>',
        "error.html seasonal-themes",
    )
    return text


def patch_pixel_enhance_js(text: str) -> str:
    # Comment out seasonal garland & snowy spruce footer mounting while keeping pixel cookie & 418 teapot sprites
    text = _replace_once(
        text,
        "  function enhanceAll() {\n    swapCookieSprite();\n    swapTeapotSprite();\n    mountFooterScene();\n    wireGarland();\n  }",
        "  function enhanceAll() {\n    swapCookieSprite();\n    swapTeapotSprite();\n    // DISABLED seasonal spruce/garland props (preserved in comments):\n    // mountFooterScene();\n    // wireGarland();\n  }",
        "pixel-enhance enhanceAll",
    )
    text = _replace_once(
        text,
        "  setTimeout(wireGarland, 2000);",
        "  // DISABLED seasonal garland: setTimeout(wireGarland, 2000);",
        "pixel-enhance wireGarland timer",
    )
    return text


PATCHERS = {
    SITE / "backend/launcher.py": patch_launcher_py,
    SITE / "backend/domain.py": patch_domain_py,
    SITE / "backend/app.py": patch_app_py,
    SITE / "frontend/index.html": patch_index_html,
    SITE / "frontend/launcher-link.html": patch_launcher_link_html,
    SITE / "frontend/error.html": patch_error_html,
    SITE / "frontend/assets/js/pixel-enhance-20261222.js": patch_pixel_enhance_js,
}


def main():
    cmd = sys.argv[1]
    backup_dir = Path(sys.argv[2])
    site_bk = backup_dir / "site-r106-orig"

    if cmd == "pre":
        for path, fn in PATCHERS.items():
            assert path.is_file(), f"Missing {path}"
            patched = fn(path.read_text(encoding="utf-8"))
            assert len(patched) > 0
        for src, _, _, _ in NEW_FILES:
            assert src.is_file(), f"Missing staged asset {src}"
        print("WEBSITE106_PRE_OK")
        return

    if cmd == "install":
        site_bk.mkdir(parents=True, exist_ok=True)
        for path, fn in PATCHERS.items():
            rel = path.relative_to(SITE)
            bk_file = site_bk / rel
            bk_file.parent.mkdir(parents=True, exist_ok=True)
            shutil.copy2(path, bk_file)
            updated = fn(path.read_text(encoding="utf-8"))
            tmp = path.with_suffix(path.suffix + ".r106tmp")
            tmp.write_text(updated, encoding="utf-8")
            st = path.stat()
            os.chmod(tmp, st.st_mode & 0o777)
            try:
                os.chown(tmp, st.st_uid, st.st_gid)
            except PermissionError:
                pass
            if path.suffix == ".py":
                py_compile.compile(str(tmp), doraise=True)
            os.replace(tmp, path)

        import pwd, grp
        for src, dst, mode, owner in NEW_FILES:
            tmp = dst.with_suffix(dst.suffix + ".r106tmp")
            shutil.copy2(src, tmp)
            os.chmod(tmp, mode)
            u, g = owner.split(":")
            try:
                os.chown(tmp, pwd.getpwnam(u).pw_uid, grp.getgrnam(g).gr_gid)
            except Exception:
                pass
            if dst.suffix == ".py":
                py_compile.compile(str(tmp), doraise=True)
            os.replace(tmp, dst)

        (backup_dir / "changed").touch()
        print("WEBSITE106_INSTALLED_OK")
        return

    if cmd == "undo":
        for path in TARGET_FILES:
            rel = path.relative_to(SITE)
            bk_file = site_bk / rel
            if bk_file.is_file():
                shutil.copy2(bk_file, path)
        for _, dst, _, _ in NEW_FILES:
            if dst.exists():
                dst.unlink()
        print("WEBSITE106_UNDONE_OK")
        return

    raise ValueError(cmd)


if __name__ == "__main__":
    main()

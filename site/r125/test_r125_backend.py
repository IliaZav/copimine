"""Automated verification suite for CopiMine R125 backend & static invariants."""
import gzip
import hashlib
import json
import os
import re
import sys
import tempfile
import unittest
from pathlib import Path

import types

WORK_SITE = Path(r"D:\Desktop\Copimine\event-2612\r125\work\site")
BASE_SITE = Path(r"D:\Desktop\Copimine\event-2612\r125\baseline\opt\copimine-site")
BLUEMAP_DIR = Path(r"D:\Desktop\Copimine\event-2612\r125\work\bluemap")

# Lightweight stubs for fastapi & backend.security when running unit tests outside prod venv
if "fastapi" not in sys.modules:
    fa = types.ModuleType("fastapi")
    class _DummyRouter:
        def __init__(self, *a, **kw): pass
        def get(self, *a, **kw): return lambda fn: fn
        def post(self, *a, **kw): return lambda fn: fn
        def put(self, *a, **kw): return lambda fn: fn
        def delete(self, *a, **kw): return lambda fn: fn
    fa.APIRouter = _DummyRouter
    fa.Request = object
    fa.Response = object
    fa.Query = lambda *a, **kw: None
    fa.HTTPException = Exception
    far = types.ModuleType("fastapi.responses")
    far.FileResponse = far.JSONResponse = far.Response = object
    sys.modules["fastapi"] = fa
    sys.modules["fastapi.responses"] = far

sys.path.insert(0, str(WORK_SITE))
if "backend.security" not in sys.modules:
    sec = types.ModuleType("backend.security")
    sec.current_user = lambda *a, **kw: {"id": "u1", "name": "Admin"}
    sec.fail = lambda code, err, msg="": (_ for _ in ()).throw(RuntimeError(f"{code}:{err}:{msg}"))
    sec.throttle = lambda *a, **kw: None
    sec.PERMISSIONS = {}
    sys.modules["backend.security"] = sec

from backend.maps import MapStorage, PublicationError  # noqa: E402
from backend.torrent import PUBLIC_ORIGIN  # noqa: E402


def _create_fake_bluemap_web(root: Path):
    root.mkdir(parents=True, exist_ok=True)
    (root / "index.html").write_text("<!doctype html><html><body>BlueMap</body></html>", encoding="utf-8")
    (root / "assets").mkdir(exist_ok=True)
    (root / "assets" / "app.js").write_text("console.log('bm');", encoding="utf-8")
    (root / "lang").mkdir(exist_ok=True)
    (root / "lang" / "ru.json").write_text('{"ok":true}', encoding="utf-8")

    maps = [
        "public_overworld", "public_nether", "public_end",
        "admin_overworld", "admin_nether", "admin_end",
    ]
    (root / "settings.json").write_text(json.dumps({
        "version": "5.31", "maps": maps, "resolutionDefault": 1.0,
    }), encoding="utf-8")

    for mid in maps:
        mdir = root / "maps" / mid
        (mdir / "tiles" / "1").mkdir(parents=True, exist_ok=True)
        (mdir / "settings.json").write_text(json.dumps({
            "name": mid,
            "hires": {"tileSize": [32, 32]} if mid.startswith("public_") else {},
            "flatView": True,
            "perspectiveView": mid.startswith("public_"),
        }), encoding="utf-8")
        # Lowres tile for both scopes
        with gzip.open(mdir / "tiles" / "1" / "x0z0.png.gz", "wb") as gz:
            gz.write(b"\x89PNG\r\n\x1a\n" + mid.encode("ascii"))
        # Extra tiles on admin_* (simulating +-20k pregen)
        if mid.startswith("admin_"):
            for i in range(1, 5):
                with gzip.open(mdir / "tiles" / "1" / f"x{i}z0.png.gz", "wb") as gz:
                    gz.write(b"\x89PNG\r\n\x1a\n" + f"{mid}-{i}".encode("ascii"))
        # Hires tile ONLY on public_*
        if mid.startswith("public_"):
            (mdir / "tiles" / "0").mkdir(parents=True, exist_ok=True)
            with gzip.open(mdir / "tiles" / "0" / "x0z0.prbm.gz", "wb") as gz:
                gz.write(b"PRBM" + mid.encode("ascii"))
        # Live player/marker files must NEVER be copied to published snapshot
        (mdir / "live").mkdir(exist_ok=True)
        (mdir / "live" / "players.json").write_text('{"players":[{"name":"Secret"}]}', encoding="utf-8")


class R125BackendTests(unittest.TestCase):
    def test_bluemap_dual_scope_publish_and_isolation(self):
        with tempfile.TemporaryDirectory() as td:
            tdp = Path(td)
            src = tdp / "bluemap_web"
            dst = tdp / "site_maps"
            _create_fake_bluemap_web(src)

            storage = MapStorage(dst, minimum_free=1024)
            ver = "a" * 32
            stats = storage.publish(src, ver)

            self.assertEqual(stats["dimensions"]["public"], ["public_overworld", "public_nether", "public_end"])
            self.assertEqual(stats["dimensions"]["private"], ["admin_overworld", "admin_nether", "admin_end"])
            self.assertGreater(stats["scopeFiles"]["private"], stats["scopeFiles"]["public"])
            self.assertEqual(storage.current()["version"], ver)

            # Public scope can read public_overworld, CANNOT read admin_overworld
            p_ok = storage.asset("public", ver, "maps/public_overworld/tiles/1/x0z0.png")
            self.assertTrue(p_ok.is_file())
            with self.assertRaises(PublicationError) as ctx:
                storage.asset("public", ver, "maps/admin_overworld/tiles/1/x0z0.png")
            self.assertEqual(str(ctx.exception), "wrong_scope")

            # Private scope can read admin_overworld (including extra pregen tiles), CANNOT read public_overworld
            a_ok = storage.asset("private", ver, "maps/admin_overworld/tiles/1/x3z0.png")
            self.assertTrue(a_ok.is_file())
            with self.assertRaises(PublicationError) as ctx2:
                storage.asset("private", ver, "maps/public_overworld/tiles/1/x0z0.png")
            self.assertEqual(str(ctx2.exception), "wrong_scope")

            # Live players.json MUST NOT be copied
            with self.assertRaises(PublicationError):
                storage.asset("public", ver, "maps/public_overworld/live/players.json")

            # Cleanup preserves current
            storage.cleanup(keep=2)
            self.assertTrue(storage.asset("public", ver, "maps/public_overworld/settings.json").is_file())

    def test_bluemap_configs_fog_of_war_and_pregen_invariants(self):
        for dim in ("overworld", "nether", "end"):
            pub_cfg = (BLUEMAP_DIR / "maps" / f"public_{dim}.conf").read_text(encoding="utf-8")
            adm_cfg = (BLUEMAP_DIR / "maps" / f"admin_{dim}.conf").read_text(encoding="utf-8")
            self.assertIn("min-inhabited-time: 20", pub_cfg)
            self.assertIn("enable-hires: true", pub_cfg)
            self.assertIn("min-inhabited-time: 0", adm_cfg)
            self.assertIn("enable-hires: false", adm_cfg)
            self.assertIn("enable-flat-view: true", adm_cfg)

    def test_absolute_https_manifest_urls(self):
        launcher_py = (WORK_SITE / "backend" / "launcher.py").read_text(encoding="utf-8")
        torrent_py = (WORK_SITE / "backend" / "torrent.py").read_text(encoding="utf-8")
        agent_py = (WORK_SITE / "backend" / "agent_api.py").read_text(encoding="utf-8")
        self.assertIn('"{public_origin}/api/v1/launcher/files/{kind}/{filename}"', launcher_py.replace('f"', '"'))
        self.assertIn('{PUBLIC_ORIGIN}/api/v1/launcher/torrents/{kind}/{filename}.torrent', torrent_py)
        self.assertNotIn('"url": f"/api/v1/launcher/catalog-file/', agent_py)
        self.assertTrue(PUBLIC_ORIGIN.startswith("https://"))

    def test_csp_inline_scripts_identical(self):
        pat = re.compile(r"<script>(.*?)</script>", re.S)
        base_scripts = pat.findall((BASE_SITE / "frontend" / "index.html").read_text(encoding="utf-8"))
        work_scripts = pat.findall((WORK_SITE / "frontend" / "index.html").read_text(encoding="utf-8"))
        self.assertEqual(len(base_scripts), 4)
        self.assertEqual(base_scripts, work_scripts)


if __name__ == "__main__":
    unittest.main(verbosity=2)

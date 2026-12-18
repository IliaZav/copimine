"""Real FastAPI and static download routing with synthetic or built pack bytes."""
import hashlib
import io
import json
import os
from pathlib import Path
import shutil
import zipfile

from fastapi.testclient import TestClient
import pytest

from backend.app import create_app
from backend.config import Settings


def test_stable_url_serves_verified_fabric_archive(tmp_path):
    directory = tmp_path / "assets" / "downloads"
    directory.mkdir(parents=True)
    file = directory / "copimine-fabric-manifest.json"
    pack = os.getenv("TEST_FABRIC_PACK_DIR")
    if pack:
        data = json.loads((Path(pack) / file.name).read_text(encoding="utf-8"))
        shutil.copyfile(Path(pack) / data["archive"]["file"], directory / data["archive"]["file"])
    else:
        jar = b"synthetic fixture"
        jar_hash = hashlib.sha256(jar).hexdigest()
        archive = directory / f"copimine-fabric-0.12.1-mc26.4-{jar_hash[:12]}.zip"
        with zipfile.ZipFile(archive, "w") as out:
            out.writestr("README.txt", "Use a separate Fabric profile.")
            out.writestr("mods/CopiMine-0.12.1+26.4.jar", jar)
        data = {"schema": 1, "minecraft": "26.4", "javaMin": 25,
                "loader": {"id": "fabric", "min": "0.20.1", "verified": "0.20.1"},
                "mod": {"file": "CopiMine-0.12.1+26.4.jar", "sha256": jar_hash, "bytes": len(jar)},
                "archive": {"file": archive.name, "sha256": hashlib.sha256(archive.read_bytes()).hexdigest(),
                            "bytes": archive.stat().st_size}}
    settings = Settings(database_url="sqlite:///" + str(tmp_path / "test.sqlite"),
                        secret_key="test-signing-key-only" * 4, public_url="http://testserver",
                        secure_cookies=False, frontend=tmp_path, private=tmp_path/"empty",
                        game_root=tmp_path/"game", map_root=tmp_path/"map")
    (tmp_path / "error.html").write_text("unavailable", encoding="utf-8")
    with TestClient(create_app(settings)) as client:
        route = "/downloads/copimine-mods.zip"
        manifest_route = "/downloads/copimine-mods.manifest.json"
        assert client.get(route).status_code == 404
        file.write_text(json.dumps(data), encoding="utf-8")
        manifest = client.get(manifest_route)
        assert manifest.status_code == 200 and manifest.json() == data
        assert manifest.headers["cache-control"] == "no-store"
        head = client.head(route, follow_redirects=False)
        assert head.status_code == 307 and head.headers["location"].endswith(data["archive"]["file"])
        assert head.headers["cache-control"] == "no-store"
        response = client.get(route)
        assert response.status_code == 200 and response.headers["content-type"] in {"application/zip", "application/x-zip-compressed"}
        assert len(response.content) == data["archive"]["bytes"]
        assert hashlib.sha256(response.content).hexdigest() == data["archive"]["sha256"]
        with zipfile.ZipFile(io.BytesIO(response.content)) as archive:
            assert archive.namelist() == ["README.txt", "mods/" + data["mod"]["file"]]
            jar_bytes = archive.read("mods/" + data["mod"]["file"])
            assert hashlib.sha256(jar_bytes).hexdigest() == data["mod"]["sha256"]
            if pack:
                with zipfile.ZipFile(io.BytesIO(jar_bytes)) as jar:
                    meta = json.loads(jar.read("fabric.mod.json"))
                    assert meta["depends"]["minecraft"] == data["minecraft"] == "26.4"
                    assert meta["depends"]["java"] == ">=25"
                    assert meta["depends"]["fabricloader"] == ">=0.20.1"
        data["archive"]["file"] = "../not-public.zip"
        file.write_text(json.dumps(data), encoding="utf-8")
        assert client.get(route).status_code == 404
        assert client.get(manifest_route).status_code == 404

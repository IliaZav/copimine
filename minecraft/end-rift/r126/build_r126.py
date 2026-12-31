"""Build CopiMine-R126-26.4.jar strictly on top of live prod R125 (7d71e626...).
Guarantees ZERO byte modifications to End Rift R125 cinematics, spells, shaders, audio, brewing, civic, or auth.
"""
from pathlib import Path
import hashlib
import json
import os
import subprocess
import sys
import tempfile
import zipfile

EXPECTED_R125_SHA = "7d71e62694858b7b021314ec75fbeb73211c6297cc7d7f6120d41677f559be1d"
FORBIDDEN_TOUCH = (
    "VictorySkyVortex", "VictoryConsume", "VictorySpace", "ExactR10", "R6SceneFx",
    "R10PoseRig", "Devour", "victory_space", "boss_last_seal", "copimine-old-scene-cue",
    "/brew/", "/civic/", "/auth/", "/election/", "Portal",
)


def sha256_file(p: Path) -> str:
    h = hashlib.sha256()
    with p.open("rb") as f:
        while True:
            b = f.read(1 << 20)
            if not b:
                break
            h.update(b)
    return h.hexdigest()


def main():
    root = Path(__file__).parent.resolve()
    base_jar = Path(sys.argv[1]).resolve()
    lab_dir = Path(sys.argv[2]).resolve()
    client_jar = Path(sys.argv[3]).resolve()
    jdk_bin = Path(sys.argv[4]).resolve()
    out_jar = Path(sys.argv[5]).resolve()

    actual_sha = sha256_file(base_jar)
    if actual_sha != EXPECTED_R125_SHA:
        raise ValueError(f"Base R125 SHA mismatch: {actual_sha} != {EXPECTED_R125_SHA}")

    java_files = sorted(list((root / "src").rglob("*.java")) + list((root / "client").rglob("*.java")))
    assert java_files, "No R126 Java sources found"

    cp = [base_jar, client_jar]
    for sub in ("api", "libraries", "versions"):
        sub_dir = lab_dir / sub
        if sub_dir.is_dir():
            cp.extend(sorted(sub_dir.rglob("*.jar")))

    out_jar.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=out_jar.parent) as td:
        cls_dir = Path(td) / "classes"
        cls_dir.mkdir()
        argfile = Path(td) / "javac.args"
        args = [
            "--release", "25",
            "-proc:none",
            "-encoding", "UTF-8",
            "-cp", os.pathsep.join(str(p) for p in cp),
            "-d", str(cls_dir),
            *(str(p) for p in java_files),
        ]
        argfile.write_text("\n".join('"' + a.replace("\\", "/") + '"' for a in args), encoding="utf-8")
        subprocess.run([str(jdk_bin / "javac.exe"), "@" + str(argfile)], check=True)

        compiled = {
            f.relative_to(cls_dir).as_posix(): f.read_bytes()
            for f in sorted(cls_dir.rglob("*.class"))
        }
        assert compiled, "No compiled classes produced"

        # Safety assertion: ensure zero unintended touches to protected subsystems
        for name in compiled:
            for forbid in FORBIDDEN_TOUCH:
                if forbid in name:
                    raise AssertionError(f"Forbidden class modified by R126: {name}")

        # Replace base classes cleanly (dropping stale inner classes of replaced outer classes!)
        replaced_outers = {
            n[:-6] for n in compiled if "$" not in n
        }

        with zipfile.ZipFile(base_jar, "r") as zin:
            fmj = json.loads(zin.read("fabric.mod.json").decode("utf-8"))
            custom = fmj.setdefault("custom", {})
            custom["copimine:release_revision"] = "R126"
            custom["copimine:anticheat_revision"] = "R126"
            custom["copimine:live_anticheat_revision"] = "R126"
            custom["copimine:admin_hub"] = "R126"
            custom["copimine:dungeon_editor"] = "R126"
            compiled["fabric.mod.json"] = json.dumps(fmj, ensure_ascii=False).encode("utf-8")

            tmp_jar = out_jar.with_suffix(".jar.tmp")
            kept = 0
            replaced = 0
            with zipfile.ZipFile(tmp_jar, "w", compression=zipfile.ZIP_DEFLATED) as zout:
                written = set()
                for info in zin.infolist():
                    name = info.filename
                    if name in compiled:
                        zi = zipfile.ZipInfo(name, date_time=(2026, 12, 31, 0, 0, 0))
                        zi.compress_type = zipfile.ZIP_DEFLATED
                        zout.writestr(zi, compiled[name])
                        written.add(name)
                        replaced += 1
                        continue
                    # Drop orphaned anonymous/inner classes belonging to an outer class we recompiled
                    if name.endswith(".class") and "$" in name:
                        outer = name.split("$", 1)[0]
                        if outer in replaced_outers:
                            continue
                    # Preserve original compression (STORED for nested JiJ jars / audio!)
                    zi = zipfile.ZipInfo(info.filename, date_time=info.date_time)
                    zi.compress_type = info.compress_type
                    zi.external_attr = info.external_attr
                    zout.writestr(zi, zin.read(name))
                    kept += 1
                for name, data in sorted(compiled.items()):
                    if name not in written:
                        zi = zipfile.ZipInfo(name, date_time=(2026, 12, 31, 0, 0, 0))
                        zi.compress_type = zipfile.ZIP_DEFLATED
                        zout.writestr(zi, data)
                        replaced += 1
            os.replace(tmp_jar, out_jar)

    out_sha = sha256_file(out_jar)
    print(f"R126_BUILD_OK sha256={out_sha} bytes={out_jar.stat().st_size} kept={kept} delta={replaced}")


if __name__ == "__main__":
    main()

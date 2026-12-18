"""Verify runtime artifact registrations against models in the common Fabric JAR."""
from pathlib import Path
import json
import re
import sys
import zipfile


def main(jar_path: str) -> None:
    root = Path(__file__).resolve().parent
    src = (root / "src/artifacts/Artifacts.java").read_text(encoding="utf-8")
    registered = re.findall(r'(?m)^\s*register\("([a-z0-9_]+)"\s*,', src)
    if not registered or len(set(registered)) != len(registered):
        raise ValueError("Artifact registry is empty or has duplicate IDs")
    drugs = (root / "src/narcotics/NarcoticsModule.java").read_text(encoding="utf-8")
    enum_body = re.search(r'enum Narcotic\s*\{([^}]+)}', drugs)
    if not enum_body:
        raise ValueError("Missing native narcotic registry")
    narcotics = [key.strip().lower() for key in enum_body.group(1).split(",")]
    expected = {"artifact_" + key for key in registered} | {"narcotic_" + key for key in narcotics}
    with zipfile.ZipFile(jar_path) as jar:
        actual = {
            entry.removeprefix("assets/copimine/items/").removesuffix(".json")
            for entry in jar.namelist()
            if entry.startswith(("assets/copimine/items/artifact_", "assets/copimine/items/narcotic_"))
            and entry.endswith(".json")
        }
        if actual != expected:
            raise ValueError(f"Native model registration mismatch: missing={expected - actual} unexpected={actual - expected}")
        if any(name.endswith("/alchemy.json") for name in jar.namelist()):
            raise ValueError("Private server recipe catalog must not be in the common JAR")
        for item in expected:
            definition = json.loads(jar.read(f"assets/copimine/items/{item}.json"))
            target = definition["model"]["model"]
            if target != f"copimine:item/{item}":
                raise ValueError(f"Wrong model reference for {item}: {target}")
            model = json.loads(jar.read(f"assets/copimine/models/item/{item}.json"))
            texture = model["textures"]["layer0"]
            domain, relative = texture.split(":", 1)
            if domain != "copimine" or not jar.read(f"assets/{domain}/textures/{relative}.png").startswith(b"\x89PNG\r\n\x1a\n"):
                raise ValueError(f"Invalid native item texture: {texture}")
    print(f"Artifact catalog PASS: {len(registered)} artifacts and {len(narcotics)} alchemy items")


if __name__ == "__main__":
    main(sys.argv[1])

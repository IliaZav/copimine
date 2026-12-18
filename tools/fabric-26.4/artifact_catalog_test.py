"""Verify runtime artifact registrations against models in the common Fabric JAR."""
from pathlib import Path
import json
import re
import sys
import zipfile
from artifact_style import EQUIPMENT, HANDHELD, SCULPTURES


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
        sprites={}
        for item in expected:
            definition = json.loads(jar.read(f"assets/copimine/items/{item}.json"))
            target = definition["model"]["model"]
            if target != f"copimine:item/{item}":
                raise ValueError(f"Wrong model reference for {item}: {target}")
            model = json.loads(jar.read(f"assets/copimine/models/item/{item}.json"))
            texture = model["textures"]["layer0"]
            domain, relative = texture.split(":", 1)
            png=jar.read(f"assets/{domain}/textures/{relative}.png")
            if domain != "copimine" or not png.startswith(b"\x89PNG\r\n\x1a\n"):
                raise ValueError(f"Invalid native item texture: {texture}")
            if item.startswith("artifact_"):
                key=item.removeprefix("artifact_")
                parent="minecraft:item/handheld" if key in HANDHELD else "minecraft:item/generated"
                if model.get("parent")!=parent:
                    raise ValueError(f"Wrong hand pose for {item}")
                if key in SCULPTURES or key.startswith("narcotic_recipe_"):
                    sprites[key]=png
        if len(set(sprites.values()))!=len(SCULPTURES)+8:
            raise ValueError("A distinct authored item icon has been lost or reused")
        for asset in EQUIPMENT:
            model=json.loads(jar.read(f"assets/copimine/equipment/{asset}.json"))
            if {str(row["texture"]) for row in model["layers"]["humanoid"]}!={"minecraft:netherite","copimine:"+asset}:
                raise ValueError(f"Armor overlay layers invalid: {asset}")
            png=jar.read(f"assets/copimine/textures/entity/equipment/humanoid/{asset}.png")
            if png[16:24]!=bytes.fromhex("0000004000000020"):
                raise ValueError(f"Wrong armor UV size: {asset}")
    print(f"Artifact catalog PASS: {len(registered)} artifacts and {len(narcotics)} alchemy items")


if __name__ == "__main__":
    main(sys.argv[1])

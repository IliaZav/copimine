"""Audit only the assembled CopiMine-R106.jar artifact. Never executes code from the handoff."""
from pathlib import Path
import ast, zipfile, hashlib, json, re, os

root = Path(__file__).resolve().parents[2]
os.chdir(root)


def digest(p):
    return hashlib.sha256(Path(p).read_bytes()).hexdigest()


raw = ast.parse(Path("r105/build_r102.py").read_text(encoding="utf-8"))
names = next(ast.literal_eval(n.value) for n in raw.body if isinstance(n, ast.Assign) and getattr(n.targets[0], "id", "") == "R76_CIVIC_CLASSES")
assert len(set(names)) == 25
assert digest("CopiMine-R76.jar") == "38abd232d1c7ee7db15eb07fc3b3921e30d64c3d092169065f6e48e1ec9c2f5f"
assert digest("CopiMine-R79.jar") == "d2b0e5fc99f83f495b4bede150c854c343720fc8f7c8ef87f1589d439f1188f7"
h = Path(os.environ.get("CM_HANDOFF", "handoff104j-codex"))
base = next((h / "candidate").glob("*R104j*.jar"))
assert digest(base) == "ed22b93814591077906bef984e4c5ed60fc1f862d7d80ddbff242e83f2fc2dfb"

ALLOWED_NON_CLASS = {
    "fabric.mod.json",
    "copimine.r106.server.mixins.json",
    "copimine.r106.client.mixins.json",
    "assets/copimine/textures/gui/tab/copimine_logo.png",
    "assets/copimine/sounds/end_rift/boss_awakening.ogg",
    "assets/copimine/sounds/end_rift/boss_rift.ogg",
    "assets/copimine/sounds/end_rift/boss_overload.ogg",
    "assets/copimine/sounds/end_rift/boss_last_seal.ogg",
}

jar = Path("CopiMine-R106.jar")
with zipfile.ZipFile(jar) as z, zipfile.ZipFile(base) as orig, zipfile.ZipFile("CopiMine-R76.jar") as civic, zipfile.ZipFile("CopiMine-R79.jar") as brew:
    files = set(z.namelist())
    assert len(files) == len(z.namelist()) >= 3200 and files.issuperset(orig.namelist()) and z.testzip() is None
    for name in names:
        assert civic.read(name) == brew.read(name) == orig.read(name) == z.read(name), name
    data = {name: json.loads(z.read(name).decode("utf-8-sig")) for name in files if name.endswith(".json")}
    mod = data["fabric.mod.json"]

    def present(k):
        assert k.split("::")[0].replace(".", "/") + ".class" in files, k

    for values in mod["entrypoints"].values():
        for entry in values:
            present(entry if isinstance(entry, str) else entry["value"])
    for item in mod["mixins"]:
        m = data[item if isinstance(item, str) else item["config"]]
        for kind in ("mixins", "client", "server"):
            for name in m.get(kind, []):
                present(m["package"] + "." + name)
    for path in ["copimine/shaders/post/lab_steam.fsh", "copimine/shaders/post/forge_heat.fsh", "copimineclient/shaders/core/wave3_portal.fsh"]:
        code = z.read("assets/" + path)
        assert b"void main" in code and code.count(b"{") == code.count(b"}"), path
    for required_asset in ALLOWED_NON_CLASS:
        assert required_asset in files, f"Missing required R106 entry: {required_asset}"
    changed = []
    for name in files:
        assert not re.search(r"(^qa/|/qa/|/(MapTrial|LaneWalker|Hands105|BrewLabTrial|NativePhaseThreeTrial|BrewMeshCheck|CivicBridgeTest|FullBridgeTrial|PersonalWaveReviewServer|MatrixHeadless|BytecodeCheck|AntiCheatCheck|AntiCheatTrial)[$.])", name), name
        if name not in orig.NameToInfo or z.read(name) != orig.read(name):
            assert (name.startswith("me/copimine/") and name.endswith(".class")) or name in ALLOWED_NON_CLASS, name
            changed.append(name)
    print("PACKAGE106 PASS", len(files), "entries", len(data), "JSON", len(changed), "changed entries; civic 25/25; composer 4/4; tab logo OK; sha256", digest(jar))

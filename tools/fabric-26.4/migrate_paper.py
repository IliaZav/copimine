"""Import an extracted Paper backup into an empty, isolated Fabric candidate.
No network, no writes to the source. Requires Python 3.11+ and PyYAML.
"""
import csv
import hashlib
import json
from pathlib import Path
import re
import shutil
import sqlite3
import sys
import uuid
import yaml


def require(ok, message):
    if not ok:
        raise ValueError(message)


def offline(name):
    raw = hashlib.md5(("OfflinePlayer:" + name).encode()).digest()
    return str(uuid.UUID(bytes=raw, version=3))


def areas(source):
    lines = []
    enabled = {}
    waves = []
    rows = list(csv.reader(source.read_text("utf8").splitlines(), delimiter="\t"))
    require(rows.pop(0) == ["CMDUNGEON", "1"], "Unsupported dungeon format")

    def add(name, kind, box, flag):
        require(re.fullmatch("[a-z0-9_-]{1,40}", name) and flag in ("true", "false"), "Bad area")
        xyz = list(map(int, box.split(",")))
        require(len(xyz) == 6 and all(a <= b for a,b in zip(xyz,xyz[3:])), "Bad cuboid")
        lines.append(f"{name} minecraft:overworld {kind} {flag} " + " ".join(map(str,xyz)))

    for row in rows:
        kind, name = row[:2]
        if kind == "ROOM":
            require(row[4] == "CopiMine" and name not in enabled, "Unknown or duplicate room")
            enabled[name] = row[3]
            add(name, "ROOM", row[5], row[3])
            add(name, "TRIGGER", row[6], row[3])
        elif kind == "SPAWN":
            require(row[3] == "CopiMine", "Unknown spawn dimension")
            add(name, "SPAWN", ",".join(row[4:7]*2), enabled[row[2]])
        elif kind == "GATE":
            require(row[5] == "CopiMine" and row[2] in enabled, "Unknown gate")
            # An enabled Fabric gate is CLOSED. Preserve an open passage until a room controller owns it.
            add(name, "GATE", row[6], "false")
        elif kind == "WAVE":
            require(name in enabled, "Missing room for wave")
            waves.append(row)
        else:
            raise ValueError("Unknown dungeon record")
    return lines, waves


def migrate(backup, target):
    sums = {}
    for line in (backup/"SHA256SUMS").read_text().splitlines():
        digest, name = line.split()
        sums[name] = digest
    for name in ("paper.tar","authme.db","copimine.dump"):
        with (backup/name).open("rb") as stream:
            require(hashlib.file_digest(stream, "sha256").hexdigest()==sums[name], "Backup mismatch")
    paper = backup / "restore"
    plugins = paper / "plugins"
    world = paper / "CopiMine"
    cfg = target / "config/copimine"
    lp = target / "mods/luckperms"
    require(not target.exists(), "Use a fresh destination")
    require(not target.resolve().is_relative_to(backup.resolve()), "Destination inside backup")
    with sqlite3.connect((backup/"authme.db").resolve().as_uri()+"?mode=ro", uri=True) as db:
        require(db.execute("pragma integrity_check").fetchone()==("ok",), "Auth integrity")
        accounts = set()
        for username, real, supported in db.execute(
            "select username,realname,password like '$SHA$%$%' from authme"):
            require(supported and real.lower()==username.lower(), "Review auth record")
            accounts.add(offline(real))
    files = {f.stem for f in (world/"players/data").glob("*.dat")}
    require(accounts and files==accounts, "Account UUID mismatch")
    for name in ("ops", "whitelist"):
        ids = json.loads((paper/(name+".json")).read_text())
        require(all(offline(r["name"])==r["uuid"] for r in ids), "Profile mismatch")
        if name=="ops":
            require(all(r["uuid"] in accounts for r in ids), "Unregistered operator")
    gen = list((world/"dimensions/minecraft").glob("*/data/minecraft/world_gen_settings.dat"))
    require(len(gen)==3 and len({f.read_bytes() for f in gen})==1, "World generators differ")
    settings = yaml.safe_load((plugins/"CopiMineWorldCore/config.yml").read_text())
    limit = settings["world_limits"]["overworld"]
    access = settings["world_access"]
    require(limit["enabled"] and limit["center_mode"]=="SPAWN" and 1000<=limit["radius"]<=100000,
            "Unsupported world border")
    flags = {dim:str(access[dim]["enabled"]).lower() for dim in ("nether","end")}
    require(set(flags.values()) <= {"true","false"}, "Invalid world access")
    rift = plugins/"CopiMineEndEvent"
    event = yaml.safe_load((rift/"event-state.yml").read_text())
    e = event["event"]
    require(e["world"]=="CopiMine" and e["phase"]=="COLLECTING" and
            not any(event["resources"]["deposited"].values()) and not e["end-unlocked"]
            and not e["boss-loot-committed"], "Active progress needs reconciliation")
    a,core = e["arena"], e["core"]
    radius = min(core[k]-a["min-"+k] for k in "xz")
    require(16<=radius<=256 and all(core[k]-a["min-"+k]==a["max-"+k]-core[k]==radius for k in "xz"),
            "Arena geometry differs")
    values = dict(world="minecraft:overworld",radius=radius)
    for k in "xyz":
        values[k] = values["core"+k.upper()] = core[k] + (0 if k=="y" else .5)
    dungeon = plugins/"CopiMineDungeon"
    lines, waves = areas(dungeon/"published-dungeons.tsv")
    target.mkdir(mode=0o700)
    cfg.mkdir(parents=True)
    lp.mkdir(parents=True)
    shutil.copytree(world,target/"CopiMine",ignore=shutil.ignore_patterns("session.lock"))
    for name in ("game_rules","scheduled_events","weather","world_gen_settings"):
        file = name+".dat"
        shutil.copy2(world/"dimensions/minecraft/overworld/data/minecraft"/file,target/"CopiMine/data/minecraft"/file)
    for name in ("ops","whitelist","banned-ips","banned-players","usercache"):
        shutil.copy2(paper/(name+".json"),target)
    for name in ("luckperms-h2-v2.mv.db","contexts.json"):
        shutil.copy2(plugins/"LuckPerms"/name,lp)
    shutil.copy2(backup/"authme.db",cfg)
    (cfg/"auth.properties").write_text("enabled=true\nallowRegistration=false\njdbcUrl=jdbc:sqlite:config/copimine/authme.db\n")
    (cfg/"arena.properties").write_text("".join(f"{k}={v}\n" for k,v in values.items()))
    flags["radius"] = limit["radius"]
    (cfg/"worlds.properties").write_text("".join(f"{k}={v}\n" for k,v in flags.items()))
    (cfg/"dungeon.layout").write_text("\n".join(lines)+"\n")
    archive = target/"legacy"
    archive.mkdir()
    for file in ("event-state.yml","event-layout.yml","end-rift-hazard-journal.yml"):
        shutil.copy2(rift/file,archive)
    for file in ("dungeons.tsv","published-dungeons.tsv"):
        shutil.copy2(dungeon/file,archive)
    for f in (world/"players").rglob("*"):
        if f.is_file():
            require(f.read_bytes()==(target/f.relative_to(paper)).read_bytes(), "Player copy mismatch")
    print("verified profiles",len(accounts),"areas",len(lines),"archived waves",len(waves),"radius",radius)


if __name__=="__main__":
    migrate(Path(sys.argv[1]),Path(sys.argv[2]))

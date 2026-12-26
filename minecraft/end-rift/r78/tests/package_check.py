import zipfile, io, json
from pathlib import Path

root = Path(__file__).resolve().parents[2]
r76_path = root / "CopiMine-R76.jar"
r78_path = root / "CopiMine-R78.jar"

FORBIDDEN_TEST_NAMES = (
    "NativePhaseThreeTrial",
    "FullBridgeTrial",
    "MapTrial",
    "RouteTrial",
    "CivicBridgeTest",
    "VerifyMotion",
    "WaveCold",
)

R76_CIVIC_CLASSES = (
    "me/copimine/fabric/election/CivicStateStore$OpRecord.class",
    "me/copimine/fabric/election/CivicStateStore$Persisted.class",
    "me/copimine/fabric/election/CivicStateStore$Receipt.class",
    "me/copimine/fabric/election/CivicStateStore.class",
    "me/copimine/fabric/election/ElectionModule$VoteReceipt.class",
    "me/copimine/fabric/election/CivicSiteRoutes.class",
    "me/copimine/fabric/election/ElectionLedger$Data.class",
    "me/copimine/fabric/election/ElectionLedger$Decision.class",
    "me/copimine/fabric/election/ElectionLedger$Entry.class",
    "me/copimine/fabric/election/ElectionLedger$Mandate.class",
    "me/copimine/fabric/election/ElectionLedger$Operation.class",
    "me/copimine/fabric/election/ElectionLedger$Reply.class",
    "me/copimine/fabric/election/ElectionLedger$Request.class",
    "me/copimine/fabric/election/ElectionLedger$Round.class",
    "me/copimine/fabric/election/ElectionLedger$Tally.class",
    "me/copimine/fabric/election/ElectionLedger$View.class",
    "me/copimine/fabric/election/ElectionLedger.class",
    "me/copimine/fabric/election/ElectionModule$1.class",
    "me/copimine/fabric/election/ElectionModule$BridgeReply.class",
    "me/copimine/fabric/election/ElectionModule$History.class",
    "me/copimine/fabric/election/ElectionModule$Phase.class",
    "me/copimine/fabric/election/ElectionModule.class",
    "me/copimine/fabric/platform/NativeSiteModule$Receipt.class",
    "me/copimine/fabric/platform/NativeSiteModule$Result.class",
    "me/copimine/fabric/platform/NativeSiteModule.class",
)

with zipfile.ZipFile(r78_path) as z, zipfile.ZipFile(r76_path) as r76:
    names = z.namelist()
    name_set = set(names)
    m = json.loads(z.read("fabric.mod.json"))
    assert m["id"] == "copimine_rift" and z.testzip() is None
    assert len(names) == len(name_set)
    for bad in FORBIDDEN_TEST_NAMES:
        hits = [n for n in names if bad in n]
        assert not hits, f"Forbidden test class(es) in {r78_path.name}: {hits}"
    for civic in R76_CIVIC_CLASSES:
        assert civic in name_set, f"Missing R76 civic/platform class: {civic}"
        assert z.read(civic) == r76.read(civic), f"R76 civic/platform class changed: {civic}"
    for sub in m["jars"]:
        a = zipfile.ZipFile(io.BytesIO(z.read(sub["file"])))
        assert a.testzip() is None
    for scope, entries in m["entrypoints"].items():
        for n in entries:
            assert n.replace(".", "/") + ".class" in name_set, n
    for row in m["mixins"]:
        conf = json.loads(z.read(row if isinstance(row, str) else row["config"]))
        for side in ("mixins", "client", "server"):
            for c in conf.get(side, []):
                assert (conf["package"] + "." + c).replace(".", "/") + ".class" in name_set, c
    n_json = 0
    n_copimine_json = 0
    for f in names:
        if f.startswith("assets/") and f.endswith(".json"):
            json.loads(z.read(f).decode("utf-8-sig"))
            n_json += 1
            if f.startswith("assets/copimine/"):
                n_copimine_json += 1
    assert n_copimine_json > 0, "No assets/copimine/**/*.json files found"
    print(
        "Verified",
        len(names),
        "entries",
        len(m["jars"]),
        "nested jars",
        sum(map(len, m["entrypoints"].values())),
        "entrypoints",
        len(m["mixins"]),
        "mixin configurations",
        n_json,
        "asset JSON files",
        f"({n_copimine_json} under assets/copimine/)",
        f"{len(R76_CIVIC_CLASSES)}/25 civic/platform classes byte-identical to R76",
    )

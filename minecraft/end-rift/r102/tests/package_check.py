import zipfile, io, json, re
from pathlib import Path

root = Path(__file__).resolve().parents[2]
r76_path = root / "CopiMine-R76.jar"
r79_path = root / "CopiMine-R79.jar"
r86_path = root / "CopiMine-R102.jar"

FORBIDDEN_TEST_NAMES = (
    "WristCheck",
    "NativePhaseThreeTrial",
    "FullBridgeTrial",
    "MapTrial",
    "RouteTrial",
    "CivicBridgeTest",
    "VerifyMotion",
    "WaveCold",
    "ProcessionCheck","BrewMeshCheck", "VaultCheck", "BrewLabTrial", "TripDspCheck", "BytecodeCheck", "DynamicsCheck", "FurnaceFixture", "PersonalWaveReviewServer", "/qa/",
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

with zipfile.ZipFile(r86_path) as z, zipfile.ZipFile(r76_path) as r76, zipfile.ZipFile(r79_path) as r79, zipfile.ZipFile(root / "CopiMine-R80.jar") as r80:
    names = z.namelist()
    name_set = set(names)
    m = json.loads(z.read("fabric.mod.json"))
    assert m["id"] == "copimine_rift" and z.testzip() is None
    assert len(names) == len(name_set) >= 3200
    renamed={"assets/copimineclient/models/entity/rift_kiln/"+part+".json" for part in ("Heat","Band","Crust")}
    with zipfile.ZipFile(root / 'release101F-dot-checkpoint/CopiMine-R101F.jar') as dot:
        expected=json.loads(dot.read("fabric.mod.json"))
        expected['custom']['copimine:event_revision']='R102'
        assert expected==m
        for key in renamed:
            assert key not in name_set and z.read(key.lower())==dot.read(key)
        for key in set(dot.namelist())-renamed-{'fabric.mod.json'}:
            if not key.endswith(".class"):assert dot.read(key)==z.read(key),key
    assert set(r79.namelist()) <= set(r80.namelist()) <= name_set|renamed
    assert not any('MatrixHeadless' in n or 'FactoryBatchMatrix' in n or 'GeyserMeshContract' in n or 'CapacityMatrix' in n for n in names)
    assert not any(n.startswith(("assets/minecraft/","assets/copimine/blockstates/")) for n in name_set-set(r79.namelist()))
    with zipfile.ZipFile(root / 'CopiMine-R78.jar') as r78:
        for civic in R76_CIVIC_CLASSES:
            assert r78.read(civic)==z.read(civic)
    for n in name_set:
        if n.endswith(".json"): json.loads(z.read(n).decode("utf-8-sig"))
    assert not any(n.endswith((".log",".env",".exe",".py",".java",".bak")) for n in name_set)
    assert all(n.split("/")[-1].split("$")[0] not in ("StageHooks","StageHooks.class") for n in names)
    for rev in range(81,94):
      with zipfile.ZipFile(root / f'CopiMine-R{rev}.jar') as prior:
        assert set(prior.namelist()) <= name_set|renamed
        for civic in R76_CIVIC_CLASSES:
            assert prior.read(civic)==z.read(civic)
        prev=json.loads(prior.read("fabric.mod.json"))
        if rev<88:
            for side,extra in {"main":["me.copimine.fabric.auth.AuthWire$Init"],"client":["me.copimine.client.auth.AuthPromptClient","me.copimine.client.brew.BrewBlueprintClient"],"server":["me.copimine.fabric.event.EventAdminCommands","me.copimine.fabric.brew.BrewBlueprintModule"]}.items():
                prev["entrypoints"][side].extend(ep for ep in extra if ep not in prev["entrypoints"][side])
        if {"config":"copimine.pack.server.mixins.json","environment":"server"} not in prev["mixins"]: prev["mixins"].append({"config":"copimine.pack.server.mixins.json","environment":"server"})
        with zipfile.ZipFile(root / "CopiMine-R93.jar") as base93:
            assert prev==json.loads(base93.read("fabric.mod.json")),rev
        for group,entries in prev['entrypoints'].items():
            for ep in entries:
                if ep=="me.copimine.client.brew.BrewBlueprintClient":
                    # R98 moved preview and admin controls under the engineer client.
                    assert "me/copimine/client/brew/BrewBlueprintClient.class" in name_set
                    ep="me.copimine.client.brew.BrewEngineerClient"
                assert ep in m['entrypoints'][group],ep
        assert all(mix in m['mixins'] for mix in prev['mixins'])
    with zipfile.ZipFile(root / 'CopiMine-R84.jar') as hotfix:
        entry='me/copimine/client/OverloadSceneRenderer.class'
        assert z.read(entry)==hotfix.read(entry)
    for bad in FORBIDDEN_TEST_NAMES:
        hits = [n for n in names if bad in n]
        assert not hits, f"Forbidden test class(es) in {r86_path.name}: {hits}"
    for civic in R76_CIVIC_CLASSES:
        assert civic in name_set, f"Missing R76 civic/platform class: {civic}"
        assert z.read(civic) == r76.read(civic) == r79.read(civic) == r80.read(civic), f"R76 civic/platform class changed: {civic}"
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
    for f in names:
        if f.startswith("assets/") and f.endswith(".json"):
            json.loads(z.read(f).decode("utf-8-sig"))
            n_json += 1
    effects=set()
    for recipe in ("feta","kola","girion","sbp","sos","drun","chups","borshevik","ashveil","soulfire","voidtear","zhuzevo"):
        stage=json.loads(z.read(f"assets/copimine/post_effect/trip_{recipe}.json"))
        effects.add(json.dumps(stage,sort_keys=True))
    assert len(effects)==12
    assert "assets/copimine/post_effect/lab_steam.json" in name_set
    assert "assets/copimine/shaders/post/lab_steam.fsh" in name_set
    # Verify shader GLSL basics
    fsh = z.read("assets/copimine/shaders/post/lab_steam.fsh").decode("utf-8")
    assert "#version 330" in fsh and "CopiMineLabSteam" in fsh and "InSampler" in fsh and "fragColor" in fsh
    # Verify uniform block name matches post_effect JSON
    pe = json.loads(z.read("assets/copimine/post_effect/lab_steam.json").decode("utf-8"))
    assert "CopiMineLabSteam" in pe["passes"][0]["uniforms"]
    uniforms=pe["passes"][0]["uniforms"]["CopiMineLabSteam"]
    assert [(u["name"],u["type"]) for u in uniforms]==[("Params","vec4"),("SteamTint","vec4")]
    assert "layout(std140)uniformCopiMineLabSteam{vec4Params;vec4SteamTint;};" in "".join(fsh.split())
    assert "130, 32)" in (root/"r102/client/me/copimine/client/brew/mixin/LabSteamUniform.java").read_text()
    for path in ["copimine/shaders/post/forge_heat.fsh","copimine/shaders/post/lab_steam.fsh","copimineclient/shaders/core/wave3_portal.fsh"]:
        code=z.read("assets/"+path).decode()
        assert code.startswith("#version 330") and code.count("{")==code.count("}") and "void main" in code
        assert z.read("assets/"+path)==(root/"r102/assets"/path).read_bytes()
    print(f"PACKAGE_CHECK PASS noTestClasses=true std140=32 shaders=4. Verified {len(names)} entries, {len(m['jars'])} nested jars, {sum(map(len, m['entrypoints'].values()))} entrypoints, {len(m['mixins'])} mixin configs, {n_json} asset JSONs, 25/25 civic/platform classes byte-identical to R76, R78, R79, R80, R81, R82, R83 & R84, lab_steam shader valid.")

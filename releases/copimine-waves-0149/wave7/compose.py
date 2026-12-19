import hashlib, json, pathlib, sys, zipfile
base, dest = map(pathlib.Path,sys.argv[1:3])
assert hashlib.sha256(base.read_bytes()).hexdigest() == "8f7546902a8ff52a3345f7be327b4c8b19e7d705f87e877ca433d17a9a5fe1df"
component = pathlib.Path(__file__).parent
classes = component / "output"
entries = {p.relative_to(classes).as_posix():p for p in classes.rglob("*.class")}
configs = {}
for side in ("server","client"):
    f = component / f"copimine.wave-seven-0149.{side}.mixins.json"
    entries[f.name] = f
    configs[f.name] = side
with zipfile.ZipFile(base) as old, zipfile.ZipFile(dest,"w",compression=zipfile.ZIP_DEFLATED) as out:
    if entries.keys() & set(old.namelist()): raise RuntimeError("Wave VII patch may not replace baseline entries")
    for item in old.infolist():
        data=old.read(item)
        if item.filename=="fabric.mod.json":
            fabric=json.loads(data)
            fabric["mixins"].extend({"config":name,"environment":side} for name,side in configs.items())
            data=(json.dumps(fabric,ensure_ascii=False,indent=2)+"\n").encode()
        out.writestr(item,data)
    for name,p in sorted(entries.items()):
        meta=zipfile.ZipInfo(name,(1980,1,1,0,0,0)); meta.compress_type=zipfile.ZIP_DEFLATED; meta.external_attr=(0o100644 << 16)
        out.writestr(meta,p.read_bytes())
with zipfile.ZipFile(base) as before, zipfile.ZipFile(dest) as after:
    assert not after.testzip()
    assert set(after.namelist()) - set(before.namelist()) == set(entries)
    assert all(before.read(name)==after.read(name) for name in before.namelist() if name!="fabric.mod.json")
print(hashlib.sha256(dest.read_bytes()).hexdigest(),dest)
print("\n".join(sorted(entries)))

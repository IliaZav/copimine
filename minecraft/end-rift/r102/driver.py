"""Wrap the verified Xerial Maven artifact for the server class loader. Keep resources, including licenses."""
from pathlib import Path
import hashlib, zipfile, json
source=Path('release102/jdbc.jar')
assert hashlib.sha256(source.read_bytes()).hexdigest()=="a3f53a2aa15ae9425a9e793bbe9c8e5288febeb4b65ef5c1a4e80d4c2045cf08"
target=source.with_name("copimine-sqlite-jdbc.jar")
target.write_bytes(source.read_bytes())
with zipfile.ZipFile(target,"a") as z:
    assert "fabric.mod.json" not in z.namelist()
    assert "org/sqlite/JDBC.class" in z.namelist()
    z.writestr(zipfile.ZipInfo("fabric.mod.json",(2026,12,28,0,0,0)),json.dumps(dict(schemaVersion=1,id="copimine_sqlite_jdbc",version="3.50.3.0",name="Xerial SQLite JDBC",environment="server")))
print("DRIVER_READY",hashlib.sha256(target.read_bytes()).hexdigest())

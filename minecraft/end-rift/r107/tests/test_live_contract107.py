"""Selected functions from the pinned live backend, with database and host probes replaced by fixtures."""
import ast,types, pathlib, time
import pytest
ROOT=pathlib.Path(__file__).resolve().parents[2]
SITE=ROOT/"r107/site"

@pytest.mark.parametrize("helper,expected",[
 (lambda _:{"authmeExists":True,"whitelisted":True},(True,True)),
 (lambda _:{"authmeExists":False,"whitelisted":False},(False,False)),
 (lambda _:{"ok":True},(None,None)),
 (lambda _:{"authmeExists":"false","whitelisted":"true"},(None,None)),
 (lambda _:(_ for _ in ()).throw(RuntimeError("helper unavailable")),(None,None))])
def test_password_unknown(helper,expected):
 tree=ast.parse((SITE/"game_identity.py").read_text(encoding="utf-8"))
 f=next(n for n in tree.body if isinstance(n,ast.FunctionDef) and n.name=="get_game_identity");f.decorator_list=[]
 env={"Request":object,"_run_helper":helper,"current_user":lambda req:{"id":"test","minecraft_name":"TestPlayer","minecraft_uuid":"fixture"},"time":time,"RENAME_COOLDOWN_S":86400}
 exec(compile(ast.Module(body=[f],type_ignores=[]),"identity-fixture","exec"),env)
 req=types.SimpleNamespace();out=env["get_game_identity"](req)
 assert out["linked"] and (out["authmeExists"],out["whitelisted"])==expected
 assert out["passwordStatusKnown"] is (expected[0] is not None)

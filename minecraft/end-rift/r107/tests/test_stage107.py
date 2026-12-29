"""Structural release preflight only. No live filesystem/database."""
import importlib.util
from pathlib import Path
import pytest
s=importlib.util.spec_from_file_location("cm_stage",Path(__file__).resolve().parents[1]/"site/stage_reviewed_site.py")
stage=importlib.util.module_from_spec(s);s.loader.exec_module(stage)
launcher='''_R106_SUPREME_NAMES = frozenset({"a"})
_R106_SUPREME_UUIDS = frozenset({})
def _is_supreme_admin_identity(name="", uuid_s="", login=""):
    return False
def _collect_user_bans(db, user_row, now_s=None):
    if _is_supreme_admin_identity(mc_name, mc_uuid, uname):
        return []
def record_game_ban(database,target_uuid,target_name):
    if _is_supreme_admin_identity(target_name, target_uuid):
        return
'''
domain='''def web_ban(target,blocked):
    _sup_names = {"a"}
    _sup_uuids={"b"}
    if blocked and (
        target.get("name") in _sup_names or target.get("uuid") in _sup_uuids
    ):
        fail(403, "supreme_admin_protected", "protected")
'''
app='''from . import anticheat_appeals
def create_app():
    app.include_router(anticheat_appeals.admin_router)
'''
def test_scope():
    a,b,c=stage.patch_backend(launcher,domain,app)
    assert "_is_supreme_admin_identity" not in a and "protected_site_row(user_row)" in a and "protected_game_target(database, target_uuid)" in a and "_sup_names" not in b
    assert "app.include_router(admin_console.router)" in c
def test_changed_baseline_refused():
    with pytest.raises(ValueError): stage.patch_backend(launcher.replace("_collect_user_bans","moved"), domain,app)

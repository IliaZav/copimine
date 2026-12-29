import importlib.util
from pathlib import Path
from pytest import fixture
spec=importlib.util.spec_from_file_location("cm107owner",Path(__file__).resolve().parents[1]/"site/owner_policy_107.py")
policy=importlib.util.module_from_spec(spec);spec.loader.exec_module(policy)
a="00000000-0000-4000-8000-000000000101";b="00000000-0000-4000-8000-000000000102"
@fixture
def identity(monkeypatch):
    monkeypatch.setenv("COPIMINE_VERIFIED_OWNERS",a+"=SudoKillDash9,"+b+"=Alvarez_227")
    monkeypatch.setenv("COPIMINE_BRIDGE_PRINCIPALS","fixture_owner:"+a+":owner,fixture_admin:"+b+":admin")
    return dict(minecraft_uuid=a,minecraft_name="SudoKillDash9",id="fixture_owner",role="owner")
def test_bound_account(identity):assert policy.protected_site_row(identity)
def test_name_not_identity(identity):assert not policy.protected_site_row({**identity,"minecraft_uuid":""})
def test_another_site_account(identity):assert not policy.protected_site_row({**identity,"id":"another"})
def test_stale_role(identity):assert not policy.protected_site_row({**identity,"role":"player"})
def test_unconfigured(identity,monkeypatch):
    monkeypatch.delenv("COPIMINE_VERIFIED_OWNERS");assert not policy.protected_site_row(identity)
def test_missing_second_account(identity,monkeypatch):
    monkeypatch.setenv("COPIMINE_BRIDGE_PRINCIPALS","fixture_owner:"+a+":owner");assert not policy.protected_site_row(identity)

def test_name_derived_id_cannot_be_provisioned(identity,monkeypatch):
    fake="00000000-0000-3000-8000-000000000101"
    monkeypatch.setenv("COPIMINE_VERIFIED_OWNERS",fake+"=SudoKillDash9,"+b+"=Alvarez_227")
    monkeypatch.setenv("COPIMINE_BRIDGE_PRINCIPALS","fixture_owner:"+fake+":owner,fixture_admin:"+b+":admin")
    assert not policy.protected_site_row({**identity,"minecraft_uuid":fake})

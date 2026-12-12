from __future__ import annotations

import subprocess
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
CONTROLLER = ROOT / "copimine-end-event" / "src" / "me" / "copimine" / "endevent" / "runtime" / "BossHitboxController.java"
POLICY = ROOT / "copimine-end-event" / "src" / "me" / "copimine" / "endevent" / "domain" / "BossHitboxProxyReconciliationPolicy.java"
RUNNER = ROOT / "tests" / "RunEndRiftEventChecks.ps1"


def read(path: Path) -> str:
    return path.read_text(encoding="utf-8")


def test_policy_owns_expected_live_missing_and_stale_math() -> None:
    source = read(POLICY)
    assert "missing.removeAll(liveKeys)" in source
    assert "stale.removeAll(expectedKeys)" in source
    assert "duplicates" in source
    assert "duplicate" in source.lower()
    assert "expectedKeys(BossHitboxProfile profile)" in source
    assert "record Key(BossHitboxProfile.PartId partId, int segmentIndex)" in source
    assert "requiresRebuild()" in source


def test_controller_repairs_before_update_and_each_damage_route() -> None:
    source = read(CONTROLLER)
    assert "BossHitboxProxyReconciliationPolicy" in source
    assert "BossHitboxProxyMetadataPolicy" in source
    assert "if (!ensureHealthy(boss))" in source
    assert source.count("ensureHealthy(boss)") >= 4
    assert "boolean rebuilt = begin(boss, repairEventId, repairGeneration);" in source
    assert "BOSS_HITBOX_PROXY_RECREATED event=" in source
    assert "part=" in source and "segment=" in source and "generation=" in source
    assert "liveReconciliation()" in source
    assert "slotMetadataMatches" in source
    assert "isCurrentEvent" in source
    assert "!proxy.isValid()" in source
    assert "getPersistentDataContainer" in source
    assert "world.getEntities()" in source
    assert "duplicates()" in source
    assert "malformed" in source
    accept_start = source.index("public boolean acceptHit(")
    accept_end = source.index("public String attackIdentity", accept_start)
    assert "ensureHealthy" in source[accept_start:accept_end]


def test_controller_does_not_reuse_a_same_tick_world_scan() -> None:
    source = read(CONTROLLER)
    assert "cachedReconciliation" not in source
    assert "lastReconciliationServerTick" not in source
    assert "indexedSlotsHealthy" not in source
    live_start = source.index("private BossHitboxProxyReconciliationPolicy.Result liveReconciliation()")
    live_end = source.index("private boolean slotMetadataMatches", live_start)
    live_source = source[live_start:live_end]
    assert "world.getEntities()" in live_source
    assert "Bukkit.getCurrentTick()" not in live_source


def test_reconciliation_is_registered_in_the_current_gate() -> None:
    runner = read(RUNNER)
    assert "BossHitboxProxyReconciliationPolicyTest" in runner
    assert "test_end_event_boss_hitbox_reconciliation_contract.py" in runner


def test_failed_proxy_rebuild_keeps_the_same_owner_and_retries_with_a_bound(tmp_path):
    source = read(CONTROLLER)
    start = source.index("private boolean ensureHealthy(")
    end = source.index("public boolean repairExhausted(", start)
    method = source[start:end]
    probe = tmp_path / "ProxyRepairProbe.java"
    probe.write_text(r'''import java.util.*;
import java.util.logging.Logger;
public class ProxyRepairProbe {
  static class Bukkit { static int tick; static int getCurrentTick(){return tick;} }
  static class LivingEntity {
    final UUID id = UUID.randomUUID(); UUID getUniqueId(){return id;}
  }
  static class BossHitboxProxyReconciliationPolicy {
    record Key(int partId,int segmentIndex) { }
    record Result(boolean requiresRebuild){
      String missing(){return "missing";} String stale(){return "";}
      String duplicates(){return "";} String malformed(){return "";}
    }
    static List<Key> expectedKeys(Object profile){return List.of();}
  }
  static class Plugin { Logger getLogger(){return Logger.getAnonymousLogger();} }
  final Plugin plugin = new Plugin(); final Object profile = new Object();
  final LivingEntity boss = new LivingEntity();
  final Map<UUID,Object> slots = new HashMap<>();
  UUID bossUuid = boss.id; String eventId = "event"; long generation = 7;
  int proxyRepairFailures, attempts; long nextProxyRepairTick;
  static final int MAX_PROXY_REPAIR_ATTEMPTS = 3;
  static final int PROXY_REPAIR_INTERVAL_TICKS = 20;
  boolean spawnAllowed;
  BossHitboxProxyReconciliationPolicy.Result liveReconciliation(){
    return new BossHitboxProxyReconciliationPolicy.Result(slots.isEmpty());
  }
  boolean begin(LivingEntity value,String expectedEvent,long expectedGeneration){
    attempts++; slots.clear(); bossUuid=null; eventId=""; generation=Long.MIN_VALUE;
    proxyRepairFailures=0; nextProxyRepairTick=0;
    if (!spawnAllowed) return false;
    bossUuid=value.id; eventId=expectedEvent; generation=expectedGeneration;
    slots.put(UUID.randomUUID(),new Object()); return true;
  }
  static void check(boolean value, String message){if(!value)throw new AssertionError(message);}
  public static void main(String[] args){
    var p=new ProxyRepairProbe();
    check(!p.ensureHealthy(p.boss),"failed admission accepted damage");
    check(p.attempts==1 && p.boss.id.equals(p.bossUuid) && p.generation==7,"failed repair lost its owner");
    check(!p.ensureHealthy(p.boss) && p.attempts==1,"same-tick damage retried the rig");
    Bukkit.tick=20; p.spawnAllowed=true;
    check(p.ensureHealthy(p.boss) && p.attempts==2 && p.slots.size()==1,"transient refusal never recovered");
    p.spawnAllowed=false; p.slots.clear();
    for(int tick=40;tick<200;tick+=20){Bukkit.tick=tick; p.ensureHealthy(p.boss);}
    check(p.attempts==5 && p.slots.isEmpty(),"permanent refusal caused an unbounded retry loop");
  }
''' + method + "\n}\n", encoding="utf-8")
    result = subprocess.run(["java", str(probe)], capture_output=True, text=True, timeout=30)
    assert result.returncode == 0, result.stdout + result.stderr


def test_exhausted_repair_has_a_dedicated_decision_point() -> None:
    controller = read(CONTROLLER)
    assert "MAX_PROXY_REPAIR_ATTEMPTS = 3" in controller
    assert "PROXY_REPAIR_INTERVAL_TICKS = 20" in controller
    assert "repairExhausted(UUID boss, long currentGeneration)" in controller
    assert "proxyRepairFailures = 0;" in controller
    event = read(ROOT / "copimine-end-event" / "src" / "me" / "copimine" / "endevent" / "CopiMineEndEvent.java")
    assert "BOSS_HITBOX_REPAIR_EXHAUSTED" in event
    assert "repairExhausted(boss.getUniqueId(), generation)" in event

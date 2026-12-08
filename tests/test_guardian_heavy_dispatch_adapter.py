"""Execute the current Guardian admission methods with simulated Bukkit owners."""

import subprocess
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
SOURCES = ROOT / "copimine-end-event/src"
MONOLITH = SOURCES / "me/copimine/endevent/CopiMineEndEvent.java"


def _method(source, declaration):
    start = source.index(declaration)
    brace = source.index("{", start)
    depth = 1
    end = brace + 1
    while depth:
        depth += (source[end] == "{") - (source[end] == "}")
        end += 1
    return source[start:end]


def test_guardian_heavy_slot_dispatches_natural_signatures_and_rebases_beam(tmp_path):
    source = MONOLITH.read_text(encoding="utf-8")
    methods = [
        _method(source, "private boolean chestBeamAvailable()"),
        _method(source, "private void tickOverloadSignatureCasts("),
        _method(source, "private static long restoreBoundedBossTimer("),
    ]
    harness = tmp_path / "GuardianHeavyDispatcherProbe.java"
    harness.write_text(
        """
import java.util.*;
import java.util.logging.*;
import me.copimine.endevent.domain.ChestBeamPolicy;
import me.copimine.endevent.domain.OverloadSignatureSchedule;
public class GuardianHeavyDispatcherProbe {
    enum BossPhase { RIFT, OVERLOAD, LAST_SEAL }
    enum BossAbilityState { NONE, TELEGRAPHING, EXECUTING }
    static final class LivingEntity {}
    static final class Registry { boolean owns(long generation) { return generation == 7; } }
    final Registry taskRegistry = new Registry();
    final OverloadSignatureSchedule overloadSignatures = new OverloadSignatureSchedule();
    final Set<UUID> tentacleHeldPlayers = new HashSet<>();
    final List<String> accepted = new ArrayList<>();
    final LivingEntity boss = new LivingEntity();
    final String eventId = "test";
    final long generation = 7L;
    BossPhase bossPhase = BossPhase.OVERLOAD, bossAbilityClockPhase = bossPhase;
    BossAbilityState bossAbilityState = BossAbilityState.NONE;
    Object bossHazardReservationId, overloadFireRingTask, overloadForgeTask;
    Object crushingGravityBounds, bossChestBeam;
    boolean guardianPhysicalMoveActive, ringBlocked, active = true;
    long eventTickCounter, bossAbilityPhaseTicks, bossChestBeamCooldownUntilTick, bossChestBeamRetryAt;
    int checkpointRequests;
    boolean isBossCombatRuntimeActive(LivingEntity value) { return boss == value && active; }
    boolean bossAmbushOwnsMajorCast() { return false; }
    boolean isKaguneRingCastActive() { return false; }
    boolean isOfficialBoss(LivingEntity value) { return boss == value; }
    Logger getLogger() { return Logger.getLogger("guardian-test"); }
    void saveStateAsync() { checkpointRequests++; }
    String startRiftFireRing(LivingEntity value) {
        if (ringBlocked) return "blocked-ring-opening";
        accepted.add("ring@" + bossAbilityPhaseTicks);
        return null;
    }
    String startInfernalForge(LivingEntity value) {
        accepted.add("forge@" + bossAbilityPhaseTicks);
        return null;
    }
    void tick(int phaseAge) {
        bossAbilityPhaseTicks = phaseAge;
        eventTickCounter = phaseAge;
        tickOverloadSignatureCasts(boss);
    }
    static void check(boolean condition, String reason) {
        if (!condition) throw new AssertionError(reason);
    }
    public static void main(String[] args) {
        var probe = new GuardianHeavyDispatcherProbe();
        probe.tick(235);
        check(probe.accepted.isEmpty(), "no early signature");
        probe.bossChestBeam = new Object();
        probe.bossAbilityState = BossAbilityState.EXECUTING;
        for (int tick = 240; tick < 485; tick += 5) probe.tick(tick);
        check(probe.accepted.isEmpty(), "busy heavy slot preserved both requests");
        probe.bossChestBeam = null;
        probe.bossAbilityState = BossAbilityState.NONE;
        check(!probe.chestBeamAvailable(), "waiting special wins over the new beam");
        probe.ringBlocked = true;
        probe.tick(485);
        check(probe.accepted.equals(List.of("forge@485")), "refused ring yields its slot");
        probe.ringBlocked = false;
        probe.tick(520);
        check(probe.accepted.size() == 1, "bounded geometry backoff");
        probe.tick(525);
        check(probe.accepted.equals(List.of("forge@485", "ring@525")), "request retains age through retry");
        for (int tick = 530; tick <= 4500; tick += 5) probe.tick(tick);
        check(probe.accepted.equals(List.of("forge@485", "ring@525", "ring@1525", "forge@2085")),
                "natural repeat uses independent cooldowns and each family stops at two");
        check(probe.checkpointRequests == 4, "every accepted opportunity is checkpointed");
        probe.bossPhase = BossPhase.LAST_SEAL;
        probe.tick(5000);
        check(probe.accepted.size() == 4, "overload casts never enter the finale");
        probe.bossAbilityClockPhase = BossPhase.LAST_SEAL;
        probe.eventTickCounter = 50;
        probe.bossAbilityPhaseTicks = 240;
        long remaining = restoreBoundedBossTimer(Map.of("beam", "200"), "beam", 2400);
        probe.bossChestBeamCooldownUntilTick = probe.eventTickCounter + remaining;
        probe.eventTickCounter = 249;
        check(!probe.chestBeamAvailable(), "restore uses remaining ticks against the new clock");
        probe.eventTickCounter = 250;
        check(probe.chestBeamAvailable(), "mobile phase uses the shared beam readiness");
        var expired = new GuardianHeavyDispatcherProbe();
        expired.bossAbilityState = BossAbilityState.EXECUTING;
        expired.tick(645);
        expired.bossAbilityState = BossAbilityState.NONE;
        expired.tick(650);
        check(expired.accepted.equals(List.of("forge@650")), "geometry queue has an independent deadline");
    }
"""
        + "\n".join(methods)
        + "\n}\n",
        encoding="utf-8",
    )
    subprocess.run(
        ["javac", "-d", str(tmp_path), "-sourcepath", str(SOURCES), str(harness)],
        check=True,
    )
    subprocess.run(["java", "-cp", str(tmp_path), "GuardianHeavyDispatcherProbe"], check=True)

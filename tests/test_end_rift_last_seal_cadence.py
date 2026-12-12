"""Run the production Last Seal cast dispatcher on the real tick-domain owner."""
from pathlib import Path
import subprocess

from tests.test_wave_navigation_adapter import extract


ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / 'copimine-end-event/src'
EVENT_SOURCE = SRC / 'me/copimine/endevent/CopiMineEndEvent.java'


def test_mobile_dispatch_reaches_all_families_without_defenders(tmp_path):
    source = EVENT_SOURCE.read_text(encoding='utf-8')
    dispatch = extract(source, 'void tickLastSealMajorCast(LivingEntity boss, long now)')
    java = tmp_path / 'MobileSealDispatchProbe.java'
    java.write_text(r'''
import java.util.*;
import java.util.logging.Logger;
import me.copimine.endevent.domain.*;
import me.copimine.endevent.runtime.MobileLastSeal;

public class MobileSealDispatchProbe {
    static class LivingEntity {}
    enum BossAbilityState { NONE }
    final UUID owner = new UUID(0, 1);
    long nextGuardianPhysicalMillis;
    MobileLastSeal.Heavy preferredLastSealAttack(LivingEntity boss) { return null; }
    final MobileLastSeal mobileLastSeal = new MobileLastSeal(7, owner, 0);
    final long generation = 7;
    final String eventId = "probe";
    final BossBrain bossBrain = new BossBrain();
    Object mobileSweep, bossHazardReservationId, crushingGravityBounds, bossChestBeam;
    long eventTickCounter, mobileGrabRecoveryUntil, bossSpellPauseUntilMillis;
    BossAbilityState bossAbilityState = BossAbilityState.NONE;
    final List<String> accepted = new ArrayList<>();
    boolean enabled = true, refuseSweep, ring;
    boolean isMobileLastSeal(LivingEntity boss) { return enabled; }
    boolean isKaguneRingCastActive() { return ring; }
    boolean hasActiveConstructLane() { return false; }
    boolean bossAmbushOwnsMajorCast() { return false; }
    List<Object> activeBossParticipants() { return List.of(owner); }
    Logger getLogger() { return Logger.getLogger("mobile-seal-dispatch"); }
    boolean startMobileSweep(LivingEntity boss) {
        if (refuseSweep) return false;
        accepted.add("SWEEP");
        return true;
    }
    Object chooseCurrentBossDecision(LivingEntity boss, List<EndRiftAiPolicy.BossSpell> candidates) {
        if (candidates.size() != 1) throw new AssertionError("each family chooses legal targets");
        return owner;
    }
    boolean castCurrentBossSpell(LivingEntity boss, EndRiftAiPolicy.BossSpell spell, boolean forced) {
        if (forced) throw new AssertionError("scheduler bypassed natural admission");
        accepted.add(spell.name());
        return true;
    }
    void runUntil(long lastTick) {
        var boss = new LivingEntity();
        for (; eventTickCounter <= lastTick; eventTickCounter += 5) tickLastSealMajorCast(boss, 0);
    }
    static void check(boolean value, String reason) {
        if (!value) throw new AssertionError(reason);
    }
    public static void main(String[] args) {
        var probe = new MobileSealDispatchProbe();
        probe.mobileLastSeal.open(true, 240);
        probe.runUntil(900);
        check(probe.accepted.subList(0, 6).equals(List.of("SWEEP", "AMBUSH_GRAB",
                "KAGUNE_ERUPTION", "KAGUNE_STAB", "SMALL_KAGUNE", "CHEST_BEAM")),
                "all six natural families dispatch without cocoon state");
        var refusal = new MobileSealDispatchProbe();
        refusal.mobileLastSeal.open(true, 240);
        refusal.refuseSweep = true;
        refusal.runUntil(260);
        check(refusal.accepted.equals(List.of("AMBUSH_GRAB")), "a refused sweep yields to the grab");
        refusal.ring = true;
        refusal.runUntil(1000);
        check(refusal.accepted.size() == 1, "an active heavy owner prevents another cast");
        refusal.ring = false;
        refusal.enabled = false;
        refusal.runUntil(1100);
        check(refusal.accepted.size() == 1, "losing the owner suppresses delayed dispatch");
    }
''' + dispatch + '}', encoding='utf-8')
    compiled = subprocess.run(
        ['javac', '-encoding', 'UTF-8', '-sourcepath', str(SRC), '-d', str(tmp_path), str(java)],
        capture_output=True, text=True)
    assert compiled.returncode == 0, compiled.stderr
    executed = subprocess.run(['java', '-cp', str(tmp_path), 'MobileSealDispatchProbe'],
                              capture_output=True, text=True)
    assert executed.returncode == 0, executed.stderr


def test_kagune_contacts_show_a_visible_impact():
    source = EVENT_SOURCE.read_text(encoding='utf-8')
    for start, end in (('LastSealRingRuntime ringRuntime() {', 'tickLastSealBeatPresentation('),
                       ('newConstructLane() {', 'private boolean hasActiveConstructLane()')):
        owner = source[source.index(start):source.index(end, source.index(start))]
        signature = 'boolean hit(LivingEntity boss, Player player, double damage)'
        hit = extract(owner.replace('public ' + signature, '    private ' + signature), signature)
        assert 'renderBossContactImpact(boss, player,' in hit


def test_mobile_grab_keeps_first_landing_protection_separate_from_cast():
    source = EVENT_SOURCE.read_text(encoding='utf-8')
    release = extract(source, 'void releaseTentaclePlayer(')
    landing = extract(source.replace('public void onGravityAnchorFallDamage(',
                                     '    private void onGravityAnchorFallDamage('),
                      'void onGravityAnchorFallDamage(')
    targets = extract(source, 'boolean isLastSealMajorTarget(')
    assert 'chooseOutwardTentacleThrow(liveBoss(), target)' in release
    assert 'mobileThrowLeases.put(target.getUniqueId()' in release
    assert 'thrown.landedAt() < 0' in landing
    assert 'throwLease.landedAt() + 40L' in targets

"""Run the production hit commit against the phase policy and explicit lifecycle seams."""
from pathlib import Path
import subprocess


ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "copimine-end-event/src/me/copimine/endevent/CopiMineEndEvent.java"
DOMAIN = ROOT / "copimine-end-event/src/me/copimine/endevent/domain"


def _method(source, signature):
    start = source.index(signature)
    opening = source.index("{", start)
    depth = 0
    for cursor in range(opening, len(source)):
        depth += (source[cursor] == "{") - (source[cursor] == "}")
        if depth == 0:
            return source[start : cursor + 1]
    raise AssertionError(f"unterminated method: {signature}")



def test_all_damage_routes_share_the_phase_aware_commit():
    source = SOURCE.read_text(encoding="utf-8")
    for signature in (
        "private void handleCurrentBossDamage(EntityDamageEvent event, LivingEntity boss, Entity source)",
        "private void handleCurrentBossProjectileDamage(ProjectileHitEvent event,",
        "private boolean applyCurrentBossProjectileDamage(LivingEntity boss, Projectile projectile)",
    ):
        adapter = _method(source, signature)
        assert "commitCurrentBossHealth(boss, result," in adapter
        assert "boss.setHealth(result.remainingHealth())" not in adapter
    sync = _method(source, "private void synchronizeBossPhase(LivingEntity boss)")
    assert "BossPhasePolicy.transition(" in sync and "bossPhase = transition.current();" in sync
    assert "lastSealEntryThreshold" not in source
    assert "handleOfficialLethalHit(" not in source


def test_commit_phase_order_receipt_restart_and_shield_admission(tmp_path):
    source = SOURCE.read_text(encoding="utf-8")
    methods = "\n".join(_method(source, signature) for signature in (
        "private BossHealthCommit commitCurrentBossHealth(",
        "private boolean resumeLastSealEntry(",
        "private boolean lastSealGuardiansAdmitted(",
        "private boolean settleLastSealEntry(",
    ))
    probe = tmp_path / "GuardianDamageProbe.java"
    probe.write_text(r"""
import java.util.*;
import java.util.logging.Logger;
import me.copimine.endevent.domain.*;

public final class GuardianDamageProbe {
    record BossHealthCommit(BossRealHealthDamagePolicy.Result result, double deferredDamage) {}
    static class Entity { final UUID id = UUID.randomUUID(); UUID getUniqueId(){ return id; } }
    static class Player extends Entity { boolean member = true; }
    static class LivingEntity extends Entity {
        final UUID identity;
        double health;
        LivingEntity(double hp){ this(hp, UUID.randomUUID()); }
        LivingEntity(double hp, UUID identity){ health = hp; this.identity = identity; }
        UUID getUniqueId(){ return identity; }
        double getHealth(){ return health; }
        void setHealth(double hp){ health = hp; }
        boolean isDead(){ return health <= 0D; }
    }
    static class DeathLedger {
        final Set<Integer> slots = new HashSet<>();
        boolean isDestroyed(int slot){ return slots.contains(slot); }
    }
    final DeathLedger guardianDeaths = new DeathLedger();
    final Set<UUID> combatHelpers = new HashSet<>();
    final List<Integer> live = new ArrayList<>();
    final List<BossPhase> entered = new ArrayList<>();
    final Player owner = new Player();
    final String eventId = "attempt";
    final long generation = 3L;
    UUID bossKillerUuid;
    BossPhase bossPhase = BossPhase.AWAKENING;
    BossRealHealthDamagePolicy.SealEntry bossSealEntry;
    boolean bossDefeatCinematicStarted, recovered, failSave, guarded = true, shield;
    int saves, commits;
    String persisted;
    boolean isActiveBossParticipant(Player player){ return player.member; }
    boolean isBossCombatRuntimeActive(LivingEntity boss){ return !recovered && !bossDefeatCinematicStarted; }
    BossPhasePolicy.DamageImmunityReason bossDamageImmunityReason(){
        if (shield) return BossPhasePolicy.DamageImmunityReason.LAST_SEAL_GUARDIANS;
        return bossSealEntry == null ? BossPhasePolicy.DamageImmunityReason.NONE
                : BossPhasePolicy.DamageImmunityReason.BOSS_CINEMATIC;
    }
    boolean tentacleGuardiansEnabled(){ return guarded; }
    boolean isTestBoss(LivingEntity boss){ return false; }
    double bossMaxHealth(LivingEntity boss){ return 10000D; }
    boolean saveStateSync(){
        saves++;
        if (failSave) return false;
        persisted = bossSealEntry == null ? null : bossSealEntry.encode();
        return true;
    }
    void blockOfficialLastSeal(LivingEntity boss, String reason){ recovered = true; }
    void synchronizeBossPhase(LivingEntity boss){
        var next = BossPhasePolicy.transition(bossPhase, boss.health, bossMaxHealth(boss));
        entered.addAll(next.entered());
        bossPhase = next.current();
    }
    int permanentTentacleTarget(boolean disposable){ return 6; }
    List<Integer> livingTentacleGuardianSlots(){ return live; }
    Logger getLogger(){ return Logger.getAnonymousLogger(); }
    void commitDisposableBossDefeat(LivingEntity boss){ throw new AssertionError("official actor"); }
    void commitOfficialBossDefeat(LivingEntity boss, Entity source){
        check(source == owner, "finisher attribution");
        commits++;
        bossDefeatCinematicStarted = true;
    }
    BossHealthCommit hit(LivingEntity boss, double damage, Player attacker){
        return commitCurrentBossHealth(boss,
                BossRealHealthDamagePolicy.apply(boss.health, damage, 1D, bossMaxHealth(boss)),
                attacker, attacker);
    }
    BossHealthCommit hit(LivingEntity boss, double damage){ return hit(boss, damage, owner); }
""" + methods + r"""
    static void check(boolean pass, String problem){ if (!pass) throw new AssertionError(problem); }
    public static void main(String[] args){
        var ordinary = new GuardianDamageProbe();
        var boss = new LivingEntity(10000);
        check(ordinary.hit(boss, 3000).result().applied(), "primary hit");
        check(ordinary.bossPhase == BossPhase.RIFT, "exact 70%");
        ordinary.hit(boss, 2000);
        check(ordinary.bossPhase == BossPhase.OVERLOAD, "exact 50%");
        ordinary.hit(boss, 2000);
        check(ordinary.bossPhase == BossPhase.LAST_SEAL, "exact 30%");
        check(boss.health == 3000 && ordinary.entered.equals(List.of(BossPhase.RIFT,
                BossPhase.OVERLOAD, BossPhase.LAST_SEAL)), "same-tick damage writes once and enters bands in order");
        check(BossPhase.forHealth(Math.nextUp(3000D), 10000) == BossPhase.OVERLOAD, "just above boundary");
        check(BossPhase.forHealth(Math.nextDown(3000D), 10000) == BossPhase.LAST_SEAL, "just below boundary");
        var crossed = new GuardianDamageProbe();
        boss = new LivingEntity(10000);
        crossed.hit(boss, 7300);
        check(boss.health == 2700 && crossed.entered.size() == 3
                && crossed.bossSealEntry == null, "nonlethal overflow was truncated");
        crossed.shield = true;
        check(!crossed.hit(boss, 9999).result().applied() && boss.health == 2700, "a real shield admitted a hit");

        var lethal = new GuardianDamageProbe();
        boss = new LivingEntity(10000);
        var crossing = lethal.hit(boss, 15000);
        check(crossing.deferredDamage == 3000 && crossing.result.appliedDamage() == 7000
                && boss.health == 3000 && lethal.commits == 0 && lethal.persisted != null, "unsettled lethal crossing");
        check(!lethal.hit(boss, 9999).result().applied() && lethal.saves == 1, "same-tick duplicate crossing");
        check(!lethal.settleLastSealEntry(boss) && lethal.bossSealEntry != null, "mere spawn request spent overflow");
        lethal.live.addAll(List.of(0, 0, 1, 2, 3, 4));
        check(!lethal.settleLastSealEntry(boss), "duplicate actor slot hid missing defender");
        lethal.guardianDeaths.slots.add(5);
        check(lethal.settleLastSealEntry(boss) && lethal.persisted == null, "actual roster plus lawful death confirms shield");
        check(lethal.settleLastSealEntry(boss) && lethal.saves == 2, "settlement replayed");
        check(!lethal.hit(boss, 3333, null).result().applied(), "ownerless victory");
        lethal.owner.member = false;
        check(!lethal.hit(boss, 3333).result().applied(), "foreign victory");
        lethal.owner.member = true;
        check(lethal.hit(boss, 3333).result().lethal() && lethal.commits == 1, "lawful terminal commit");
        check(!lethal.hit(boss, 3333).result().applied() && lethal.commits == 1, "duplicate terminal commit");

        var failed = new GuardianDamageProbe();
        boss = new LivingEntity(10000);
        failed.failSave = true;
        check(!failed.hit(boss, 10000).result().applied() && boss.health == 10000
                && failed.recovered && failed.commits == 0, "failed receipt write changed HP or won");
        var restored = new GuardianDamageProbe();
        restored.bossSealEntry = BossRealHealthDamagePolicy.SealEntry.decode(failed.bossSealEntry.encode());
        boss = new LivingEntity(10000, boss.getUniqueId());
        check(restored.resumeLastSealEntry(boss) && boss.health == 3000, "restart before prefix health write");
        check(restored.resumeLastSealEntry(boss) && boss.health == 3000, "restart replayed an already written prefix");
        check(!restored.resumeLastSealEntry(new LivingEntity(3000)) && restored.recovered, "receipt landed on another actor");

        var failedSettlement = new GuardianDamageProbe();
        boss = new LivingEntity(10000);
        failedSettlement.hit(boss, 10000);
        failedSettlement.live.addAll(List.of(0, 1, 2, 3, 4, 5));
        failedSettlement.failSave = true;
        check(!failedSettlement.settleLastSealEntry(boss) && failedSettlement.bossSealEntry != null
                && failedSettlement.recovered && failedSettlement.commits == 0, "failed settlement destroyed receipt");
    }
}
""", encoding="utf-8")
    result = subprocess.run(
        ["javac", "-encoding", "UTF-8", "-sourcepath", str(ROOT / "copimine-end-event/src"),
         "-d", str(tmp_path), str(probe)],
        capture_output=True, text=True, timeout=45,
    )
    assert result.returncode == 0, result.stdout + result.stderr
    result = subprocess.run(
        ["java", "-cp", str(tmp_path), "GuardianDamageProbe"],
        capture_output=True, text=True, timeout=20,
    )
    assert result.returncode == 0, result.stdout + result.stderr

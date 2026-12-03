"""Execute the production tentacle hit adapters against a real lifecycle controller."""

from pathlib import Path
import subprocess

import pytest


ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "copimine-end-event/src/me/copimine/endevent/CopiMineEndEvent.java"
SOURCE_ROOT = ROOT / "copimine-end-event/src"


def _method(source: str, signature: str) -> str:
    start = source.index(signature)
    opening = source.index("{", start)
    depth = 0
    for cursor in range(opening, len(source)):
        if source[cursor] == "{":
            depth += 1
        elif source[cursor] == "}":
            depth -= 1
            if depth == 0:
                return source[start : cursor + 1]
    raise AssertionError(f"unterminated method: {signature}")


@pytest.fixture(scope="module")
def tentacle_hit_probe(tmp_path_factory):
    source = SOURCE.read_text(encoding="utf-8")
    methods = "\n".join(
        _method(source, signature)
        for signature in (
            "public void onTentacleGuardianDamage(EntityDamageByEntityEvent event)",
            "public void onTentacleGuardianProjectile(ProjectileHitEvent event)",
            "private void applyTentacleGuardianDamage(ItemDisplay display, double damage,",
            "private double tentacleMaxHealth(TentacleAnimationPolicy.Kind kind)",
        )
    )
    directory = tmp_path_factory.mktemp("tentacle-hit-adapter")
    probe = directory / "TentacleHitAdapterProbe.java"
    probe.write_text(
        r'''
import java.util.*;
import java.util.logging.Logger;
import me.copimine.endevent.domain.BossPhase;
import me.copimine.endevent.domain.TentacleAnimationPolicy;
import me.copimine.endevent.domain.TentacleGuardianPolicy;
import me.copimine.endevent.domain.SmallKagunePolicy;
import me.copimine.endevent.runtime.TentacleController;

public class TentacleHitAdapterProbe {
    enum EventPhase { BOSS_ACTIVE, RECOVERY_REQUIRED }
    enum Sound { BLOCK_RESPAWN_ANCHOR_DEPLETE, BLOCK_AMETHYST_BLOCK_RESONATE }
    enum SoundCategory { HOSTILE }
    static final class World {
        int sounds;
        void playSound(Object loc, Sound sound, SoundCategory category, float volume, float pitch) {
            sounds++;
        }
    }
    static final class ItemDisplay {
        final UUID id = new UUID(0, 1);
        final World world = new World();
        double health = 60;
        UUID getUniqueId() { return id; }
        World getWorld() { return world; }
        Object getLocation() { return this; }
    }
    static class Entity {
        final UUID id = UUID.randomUUID();
        UUID getUniqueId() { return id; }
    }
    static final class Player extends Entity {
        final UUID id = new UUID(0, 2);
        UUID getUniqueId() { return id; }
    }
    static final class EntityDamageByEntityEvent {
        final ItemDisplay target;
        final Entity attacker;
        double finalDamage = 10;
        boolean cancelled;
        EntityDamageByEntityEvent(ItemDisplay target, Entity attacker, boolean cancelled) {
            this.target = target; this.attacker = attacker; this.cancelled = cancelled;
        }
        ItemDisplay getEntity() { return target; }
        Entity getDamager() { return attacker; }
        boolean isCancelled() { return cancelled; }
        void setCancelled(boolean value) { cancelled = value; }
        double getDamage() { return 10; }
        double getFinalDamage() { return finalDamage; }
    }
    static class Projectile extends Entity {
        final Player shooter;
        boolean removed;
        Projectile(Player shooter) { this.shooter = shooter; }
        Player getShooter() { return shooter; }
        void remove() { removed = true; }
    }
    static final class AbstractArrow extends Projectile {
        AbstractArrow(Player shooter) { super(shooter); }
        double getDamage() { return 10; }
    }
    static final class ProjectileHitEvent {
        final ItemDisplay target;
        final Projectile projectile;
        boolean cancelled;
        ProjectileHitEvent(ItemDisplay target, Projectile projectile, boolean cancelled) {
            this.target = target; this.projectile = projectile; this.cancelled = cancelled;
        }
        ItemDisplay getHitEntity() { return target; }
        Projectile getEntity() { return projectile; }
        boolean isCancelled() { return cancelled; }
        void setCancelled(boolean value) { cancelled = value; }
    }
    static final class Config { String environment() { return "local"; } }

    final Config config = new Config();
    final ItemDisplay display = new ItemDisplay();
    final Player player = new Player();
    final TentacleController tentacleController = new TentacleController();
    final Map<Integer, Double> tentacleGuardianHealth = new HashMap<>();
    final Map<Integer, Long> tentacleGuardianRespawnDeadlineMillis = new HashMap<>();
    // Contract 17.1: a real kill reaches the durable death ledger. The probe
    // supplies a ledger; the assertions here are about the hit window, so the
    // ledger only has to exist and accept the record.
    final me.copimine.endevent.domain.GuardianDeathLedger guardianDeaths =
            new me.copimine.endevent.domain.GuardianDeathLedger(17L);
    final Set<Integer> tentacleGuardianWarnedSlots = new HashSet<>();
    final Map<UUID, Long> tentacleNextAttackTick = new HashMap<>();
    private record TentacleRegionHit(UUID display, UUID attack) { }
    final Map<TentacleRegionHit, Long> tentacleRegionHits = new HashMap<>();
    boolean rigContact = true;
    final Object keyTentacleHealth = new Object(), keyTentacleHealthState = new Object();
    final Object keyTentacleRegion = new Object();
    final double TENTACLE_TEMPORARY_MAX_HEALTH = 20;
    final String eventId = "hit-window-probe";
    final long generation = 17, tentacleActiveMillis = 0;
    long eventTickCounter = 100;
    EventPhase phase = EventPhase.BOSS_ACTIVE;
    String recoveryReason;boolean saveFails;int saves, queuedSaves;
    boolean saveStateSync(){saves++;require(tentacleGuardianHealth.get(0)==0.0 && guardianDeaths.isDestroyed(0),"death checkpoint omitted receipt");return !saveFails;}
    void saveStateAsync(){queuedSaves++;}
    void forcePhase(EventPhase p,String reason){phase=p;}
    BossPhase bossPhase = BossPhase.LAST_SEAL;
    int visualUpdates, stateChanges;
    void onPermanentGuardianDefeated(int slot) {
        require(saves == 1 && guardianDeaths.isDestroyed(slot), "shield receipt preceded durable death");
    }

    TentacleHitAdapterProbe() {
        tentacleController.begin(generation);
        require(tentacleController.register(generation, display.id,
                TentacleAnimationPolicy.Kind.PERMANENT, 0, 0,
                TentacleAnimationPolicy.State.SHIELD_CHANNEL), "registration failed");
        tentacleGuardianHealth.put(0, 60.0);
        guardianDeaths.markAlive(0);
    }
    ItemDisplay tentacleDisplayForHitbox(ItemDisplay hitbox) { return hitbox; }
    boolean permanentKaguneContact(ItemDisplay item, Entity source) { return rigContact; }
    int readInt(ItemDisplay item, Object key, int fallback) { return fallback; }
    boolean isActiveBossParticipant(Player attacker) { return attacker == player; }
    Player playerDamageOwner(Object source) {
        return source instanceof Player p ? p : source instanceof Projectile p ? p.shooter : null;
    }
    boolean tentacleDamageWindowOpen() { return true; }
    int eventScalePlayers() { return 2; }
    record SmallTuning(double health) { }
    SmallTuning smallKaguneTuning() { return new SmallTuning(12); }
    int tentacleRespawnDelayTicks() { return 1800; }
    double readDouble(ItemDisplay item, Object key, double fallback) { return item.health; }
    String readString(ItemDisplay item, Object key) { return "updated"; }
    Logger getLogger() { return Logger.getAnonymousLogger(); }
    void updateTentacleGuardianHealthVisual(ItemDisplay item, double hp, double maximum) {
        visualUpdates++; item.health = hp;
    }
    void setTentacleState(ItemDisplay item, TentacleAnimationPolicy.State state, UUID target) {
        stateChanges++;
        require(tentacleController.transition(generation, item.id, state, 1, target),
                "state transition failed");
    }
''' + methods + r'''
    static void require(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
    void acceptedFirstHit() {
        onTentacleGuardianDamage(new EntityDamageByEntityEvent(display, player, false));
        require(tentacleGuardianHealth.get(0) == 50.0, "first hit must deduct 10 HP");
        require(tentacleController.state(display.id).state()
                == TentacleAnimationPolicy.State.HIT_RECOVERY, "first hit enters recovery");
    }
    void assertUnchanged(String reason) {
        require(tentacleGuardianHealth.get(0) == 50.0,
                reason + " must not drain HP; actual=" + tentacleGuardianHealth.get(0));
        require(tentacleController.state(display.id).state()
                == TentacleAnimationPolicy.State.HIT_RECOVERY, reason + " must not restart animation");
        require(visualUpdates == 1 && stateChanges == 1 && display.world.sounds == 1,
                reason + " must not emit a second hit reaction");
    }
    public static void main(String[] args) {
        var probe = new TentacleHitAdapterProbe();
        switch (args[0]) {
            case "small-accepted", "small-cancelled" -> {
                probe.tentacleController.remove(probe.display.id);
                require(probe.tentacleController.register(probe.generation, probe.display.id,
                        TentacleAnimationPolicy.Kind.SMALL, 0, 0,
                        TentacleAnimationPolicy.State.SMALL_WINDUP), "small registration failed");
                probe.display.health = 12;
                boolean cancelled = args[0].equals("small-cancelled");
                var hit = new EntityDamageByEntityEvent(probe.display, probe.player, cancelled);
                hit.finalDamage = 3;
                probe.onTentacleGuardianDamage(hit);
                require(probe.display.health == (cancelled ? 12 : 9)
                        && probe.queuedSaves == (cancelled ? 0 : 1),
                        "accepted small HP must queue exactly one roster checkpoint");
                require(probe.saves == 0 && probe.tentacleGuardianHealth.get(0) == 60.0
                        && probe.guardianDeaths.destroyedCount() == 0,
                        "small hit mutated permanent guardian ownership");
            }
            case "lethal", "lethal-save-failed" -> {
                probe.saveFails=args[0].equals("lethal-save-failed");
                var hit=new EntityDamageByEntityEvent(probe.display,probe.player,false);hit.finalDamage=60;
                probe.onTentacleGuardianDamage(hit);
                require(probe.saves==1 && probe.guardianDeaths.isDestroyed(0)
                        && probe.tentacleGuardianRespawnDeadlineMillis.isEmpty(),"kill receipt was not committed without a respawn timer");
                if(probe.saveFails) require(probe.phase==EventPhase.RECOVERY_REQUIRED
                        && probe.visualUpdates==0 && probe.stateChanges==0 && probe.display.world.sounds==0,
                        "failed death commit published a kill");
                else require(probe.tentacleController.state(probe.display.id).state()==TentacleAnimationPolicy.State.DYING,
                        "committed death did not animate");
            }
            case "due-attack" -> {
                probe.tentacleNextAttackTick.put(probe.display.id, 100L);
                probe.onTentacleGuardianDamage(new EntityDamageByEntityEvent(probe.display, probe.player, false));
                require(probe.tentacleGuardianHealth.get(0) == 50.0, "due attack must not make the guardian invulnerable");
                require(probe.stateChanges == 0 && probe.tentacleNextAttackTick.get(probe.display.id) == 100L,
                        "accepted hit must not cancel or postpone the due attack");
            }
            case "heavy-strike-recovery" -> {
                probe.tentacleController.remove(probe.display.id);
                require(probe.tentacleController.register(probe.generation, probe.display.id,
                        TentacleAnimationPolicy.Kind.PERMANENT, 0, 0,
                        TentacleAnimationPolicy.State.SMALL_RECOVERY), "guardian registration failed");
                probe.onTentacleGuardianDamage(new EntityDamageByEntityEvent(probe.display, probe.player, false));
                require(probe.tentacleGuardianHealth.get(0) == 50.0 && probe.visualUpdates == 1,
                        "a player can damage the guardian while it recovers from its heavy strike");
                require(probe.stateChanges == 0,
                        "damage during the recovery animation must not restart its clock");
            }
            case "held-player-and-ally-hit" -> {
                probe.tentacleController.remove(probe.display.id);
                require(probe.tentacleController.register(probe.generation, probe.display.id,
                        TentacleAnimationPolicy.Kind.PERMANENT, 0, 0,
                        TentacleAnimationPolicy.State.HOLD), "guardian registration failed");
                probe.onTentacleGuardianDamage(new EntityDamageByEntityEvent(probe.display, probe.player, false));
                require(probe.tentacleGuardianHealth.get(0) == 50.0
                        && probe.tentacleController.state(probe.display.id).state()
                                == TentacleAnimationPolicy.State.HOLD && probe.stateChanges == 0,
                        "ally's legal hit must remove HP without breaking hold");
            }
            case "reduced-final-damage" -> {
                var hit = new EntityDamageByEntityEvent(probe.display, probe.player, false);
                hit.finalDamage = 2;
                probe.onTentacleGuardianDamage(hit);
                require(probe.tentacleGuardianHealth.get(0) == 58.0,
                        "reduced final damage must not be replaced by raw damage");
            }
            case "zero-final-damage" -> {
                var hit = new EntityDamageByEntityEvent(probe.display, probe.player, false);
                hit.finalDamage = 0;
                probe.onTentacleGuardianDamage(hit);
                require(probe.tentacleGuardianHealth.get(0) == 60.0 && probe.visualUpdates == 0,
                        "fully blocked damage must have no custom health or hurt effect");
            }
            case "projectile-transaction" -> {
                var arrow = new AbstractArrow(probe.player);
                probe.onTentacleGuardianProjectile(new ProjectileHitEvent(probe.display, arrow, false));
                require(probe.tentacleGuardianHealth.get(0) == 60.0 && !arrow.removed,
                        "collision must wait for the native damage/protection transaction");
                var hit = new EntityDamageByEntityEvent(probe.display, arrow, false);
                hit.finalDamage = 3;
                probe.onTentacleGuardianDamage(hit);
                require(probe.tentacleGuardianHealth.get(0) == 57.0,
                        "player-owned projectile final damage must be accepted exactly once");
            }
            case "projectile-multipart-dedupe" -> {
                var arrow = new AbstractArrow(probe.player);
                var hit = new EntityDamageByEntityEvent(probe.display, arrow, false);
                hit.finalDamage = 3;
                probe.onTentacleGuardianDamage(hit);
                probe.eventTickCounter++;
                probe.onTentacleGuardianDamage(new EntityDamageByEntityEvent(probe.display, arrow, false));
                require(probe.tentacleGuardianHealth.get(0) == 57.0,
                        "one projectile UUID damaged overlapping segments more than once");
                probe.onTentacleGuardianDamage(new EntityDamageByEntityEvent(probe.display,
                        new AbstractArrow(probe.player), false));
                require(probe.tentacleGuardianHealth.get(0) == 47.0,
                        "distinct projectiles from one shooter were merged");
            }
            case "outside-visible-rig" -> {
                probe.rigContact = false;
                var arrow = new AbstractArrow(probe.player);
                var collision = new ProjectileHitEvent(probe.display, arrow, false);
                probe.onTentacleGuardianProjectile(collision);
                require(collision.cancelled, "unused part of a native box blocked a projectile");
                probe.onTentacleGuardianDamage(new EntityDamageByEntityEvent(probe.display, probe.player, false));
                require(probe.tentacleGuardianHealth.get(0) == 60.0 && probe.visualUpdates == 0,
                        "unused part of a native box accepted a hit");
            }
            case "melee-recovery" -> {
                probe.acceptedFirstHit();
                probe.onTentacleGuardianDamage(new EntityDamageByEntityEvent(
                        probe.display, probe.player, false));
                probe.assertUnchanged("melee during HIT_RECOVERY");
            }
            case "projectile-recovery" -> {
                probe.acceptedFirstHit();
                probe.onTentacleGuardianProjectile(new ProjectileHitEvent(probe.display,
                        new AbstractArrow(probe.player), false));
                probe.assertUnchanged("projectile during HIT_RECOVERY");
            }
            case "cancelled-melee" -> {
                var hit = new EntityDamageByEntityEvent(probe.display, probe.player, true);
                probe.onTentacleGuardianDamage(hit);
                require(probe.tentacleGuardianHealth.get(0) == 60.0 && probe.visualUpdates == 0
                        && probe.stateChanges == 0 && probe.display.world.sounds == 0,
                        "previously cancelled melee changed guardian state");
            }
            case "cancelled-projectile" -> {
                var projectile = new AbstractArrow(probe.player);
                probe.onTentacleGuardianProjectile(new ProjectileHitEvent(probe.display,
                        projectile, true));
                require(probe.tentacleGuardianHealth.get(0) == 60.0 && probe.visualUpdates == 0
                        && probe.stateChanges == 0 && probe.display.world.sounds == 0
                        && !projectile.removed, "previously cancelled projectile changed state");
            }
            default -> throw new AssertionError("unknown scenario: " + args[0]);
        }
    }
}
''',
        encoding="utf-8",
    )
    compiled = subprocess.run(
        ["javac", "-proc:none", "-encoding", "UTF-8", "-sourcepath", str(SOURCE_ROOT),
         "-d", str(directory), str(probe)],
        capture_output=True, text=True, encoding="utf-8", errors="replace",
    )
    assert compiled.returncode == 0, compiled.stdout + compiled.stderr
    return directory


@pytest.mark.parametrize(
    "scenario",
    ["melee-recovery", "projectile-recovery", "cancelled-melee", "cancelled-projectile",
     "reduced-final-damage", "zero-final-damage", "projectile-transaction", "due-attack",
     "small-accepted", "small-cancelled", "heavy-strike-recovery",
     "outside-visible-rig", "projectile-multipart-dedupe", "held-player-and-ally-hit"],
)
def test_authoritative_hit_window_and_prior_cancellation(tentacle_hit_probe, scenario):
    executed = subprocess.run(
        ["java", "-cp", str(tentacle_hit_probe), "TentacleHitAdapterProbe", scenario],
        capture_output=True, text=True, encoding="utf-8", errors="replace",
    )
    assert executed.returncode == 0, executed.stdout + executed.stderr


@pytest.mark.parametrize("scenario", ["lethal", "lethal-save-failed"])
def test_guardian_death_commits_before_presentation(tentacle_hit_probe, scenario):
    result = subprocess.run(["java", "-cp", str(tentacle_hit_probe), "TentacleHitAdapterProbe", scenario],
                            capture_output=True, text=True)
    assert result.returncode == 0, result.stdout + result.stderr

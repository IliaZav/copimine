"""Exercise production guardian respawn, saved HP, warning and regeneration fencing."""

from pathlib import Path
import subprocess

from tests.test_boss_phase_damage_transaction_adapter import _method


ROOT = Path(__file__).resolve().parents[1]
SOURCES = ROOT / "copimine-end-event/src"


def test_guardian_recovery_preserves_damage_and_independent_effective_deadlines(tmp_path):
    source = (SOURCES / "me/copimine/endevent/CopiMineEndEvent.java").read_text(encoding="utf-8")
    signatures = (
        "private void ensurePermanentTentacles(",
        "private boolean allTentacleGuardiansDefeated(",
        "private boolean commitTentacleGuardianDeathWindow(",
        "private void recordTentacleGuardianSpawnFailure(",
        "private boolean tentacleGuardianRegenerationDisabled()",
        "private void tickGuardianProtectedRegeneration(",
        "public void onBossGuardianRegeneration(",
        "private void restoreTentacleGuardianState(",
        "private void encodeTentacleGuardianState(",
        "private int permanentTentacleTarget(",
        "private void tickTentaclesWithoutGuardians(",
        "private void tickCurrentTentacles(",
        "private boolean canStartPermanentGuardianCapture()",
        "private boolean chestBeamReservationDue()",
        "private boolean permanentGuardianCaptureActive()",
        "private void trimTentacles(",
        "private static boolean terminalTentacleAnimation(",
    )
    methods = "\n".join(_method(source, signature) for signature in signatures)
    probe = tmp_path / "GuardianRespawnRecoveryProbe.java"
    probe.write_text(r'''
import java.util.*;
import java.util.stream.*;
import java.util.logging.*;
import me.copimine.endevent.domain.*;
import me.copimine.endevent.runtime.TentacleController;
public class GuardianRespawnRecoveryProbe {
    // Small-enemy restoration is a separate IO owner. This fixture has none pending.
    static class SmallRecovery { boolean tick(UUID event,long generation,long tick){return true;} }
    SmallRecovery smallKaguneRecovery;

    long cocoonFallGeneration=Long.MIN_VALUE;
    boolean cocoonFallStarted,cocoonLandingPlayed;
    int cocoonFallElapsedTicks=-1,cocoonFallMoveFailures;
    static final String COCOON_FALL_HEIGHT_KEY="boss-cocoon-fall-hover-height";
    double cocoonFallHoverHeight=BossFinalSealAnchorPolicy.HOVER_HEIGHT;
    // This recovery fixture starts with no committed spell or player capture.
    Object bossChestBeam, crushingGravityBounds, bossHazardReservationId;
    final Map<UUID, UUID> tentacleHeldPlayers = new HashMap<>();
    long bossChestBeamCooldownUntilTick, bossChestBeamRetryAt;
    long bossAbilityPhaseTicks;
    boolean isKaguneRingCastActive(){return false;}
    boolean isLastSealMajorTarget(Player player){return true;}
    // Production cadence is keyed by a String event id; this probe keys
    // ownership by UUID. The wrapper keeps both sides honest.
    static final class Cadence {
        final me.copimine.endevent.domain.SmallKaguneCadence inner=
                new me.copimine.endevent.domain.SmallKaguneCadence();
        void restore(java.util.Map<String,String> saved, UUID event, long generation){
            inner.restore(saved, event.toString(), generation);
        }
        java.util.Map<String,String> snapshot(UUID event, long generation){
            return inner.snapshot(event.toString(), generation);
        }
    }
    final Cadence smallKaguneCadence=new Cadence();
    me.copimine.endevent.domain.CocoonFallPolicy.Stage cocoonFallStage=
            me.copimine.endevent.domain.CocoonFallPolicy.Stage.COCOONED;

    enum EventPhase { COLLECTING, BOSS_ACTIVE, RECOVERY_REQUIRED }
    enum Particle { SCULK_SOUL }
    enum Sound { BLOCK_SCULK_SENSOR_CLICKING, ENTITY_PLAYER_ATTACK_SWEEP,
        ENTITY_WARDEN_HEARTBEAT, BLOCK_SCULK_CATALYST_BLOOM }
    enum SoundCategory { HOSTILE }
    static class Entity {
        final UUID id = UUID.randomUUID(); boolean valid=true, dead=false;
        UUID getUniqueId(){return id;} boolean isValid(){return valid;} boolean isDead(){return dead;}
        Location getLocation(){return new Location();}
        World getWorld(){return getLocation().getWorld();}
    }
    static class LivingEntity extends Entity { double hp=60; double getHealth(){return hp;} void setHealth(double v){hp=v;} }
    static class Player extends LivingEntity { }
    static class ItemDisplay extends Entity { final Location location=new Location();
        Location getLocation(){return location;}
        // A guardian strike re-aims the display along the committed heading.
        void setRotation(float yaw,float pitch){} }
    static class Vector {
        double x,y,z; Vector(){} Vector(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
        Vector setY(double value){y=value;return this;}
        Vector subtract(Vector o){return new Vector(x-o.x,y-o.y,z-o.z);}
        double lengthSquared(){return x*x+y*y+z*z;}
    }
    static class Location { final World world=new World();
        Vector direction=new Vector(0,0,1);
        World getWorld(){return world;} public Location clone(){return this;}
        Location add(double x,double y,double z){return this;}
        Vector toVector(){return new Vector();}
        Location setDirection(Vector v){direction=v;return this;}
        float getYaw(){return 0F;} }
    static class World { int warnings;
        void spawnParticle(Particle p,Location l,int count,double x,double y,double z,double extra){warnings++;}
        void playSound(Location l,Sound s,SoundCategory c,float volume,float pitch){} }
    static class EntityRegainHealthEvent { final Entity entity; boolean cancelled;
        EntityRegainHealthEvent(Entity e){entity=e;} Entity getEntity(){return entity;}
        void setCancelled(boolean value){cancelled=value;} }
    final TentacleController tentacleController=new TentacleController();
    final Map<Integer,Double> tentacleGuardianHealth=new HashMap<>();
    final Map<Integer,Long> tentacleGuardianRespawnDeadlineMillis=new HashMap<>();
    // Contract 17.1: the death ledger is the authority that refuses a spawn for
    // a destroyed slot, so the spawn loop reads it on every tick.
    me.copimine.endevent.domain.GuardianDeathLedger guardianDeaths=
            new me.copimine.endevent.domain.GuardianDeathLedger(7L);
    // Contract 22.1: committing the death window now also starts the authored
    // cocoon fall, so the probe must accept that call.
    void beginCocoonFall(LivingEntity boss){
        cocoonFallStarted=true;cocoonFallGeneration=generation;
        cocoonFallStage=CocoonFallPolicy.Stage.FALLING;cocoonFallElapsedTicks=0;
    }
    final Set<Integer> tentacleGuardianWarnedSlots=new HashSet<>();
    final Map<Integer,Integer> tentacleGuardianSpawnFailures=new HashMap<>();
    final Map<UUID,Entity> ownedEntities=new HashMap<>();
    final Map<UUID,UUID> tentacleHitboxesByDisplay=new HashMap<>();
    final Map<UUID,UUID> tentacleDisplaysByHitbox=new HashMap<>();
    // The Last Seal checkpoint now stores the two-stage ground collapse and its
    // cooldown; restore/encode read both, so the probe owns the same fields.
    int lastSealGroundCollapse;
    long nextLastSealGroundCollapseTick;
    static final String LAST_SEAL_GROUND_COLLAPSE="boss-last-seal-ground-collapse";
    // A permanent display is reconciled against every modelled Kagune section;
    // this fixture stages plain displays, so "live" means the owned body exists.
    boolean permanentKaguneCarriersLive(UUID displayId){
        Entity entity=ownedEntities.get(displayId);
        return entity!=null&&entity.isValid()&&!entity.isDead();
    }
    long generation=7, tentacleGuardianRegenerationDisabledGeneration=Long.MIN_VALUE;
    // The escalation denominator is frozen once at phase entry; the probe models
    // the field so the real spawn reconciler and cadence can both read it.
    int guardianRosterOriginal;
    long tentacleActiveMillis=0, tentacleDamageWindowEndsMillis=-1;
    double tentacleGuardianRegenerationGranted, tentacleGuardianRegenerationNextStepMillis;
    double regenHeals; double bossMaxHealthValue=60;
    EventPhase phase=EventPhase.BOSS_ACTIVE;
    BossPhase bossPhase=BossPhase.LAST_SEAL;
    final UUID eventId=UUID.randomUUID(); final LivingEntity boss=new LivingEntity();
    // The small-Kagune clock is keyed by the production String event id, not
    // by the UUID this probe uses for ownership checks.
    final String eventKey=eventId.toString();
    final Location position=new Location();
    int admitted=10, online=10, spawnAttempts, spawned, saves, breaks, temporaryTicks; boolean failSpawn, saveFails;
    String recoveryReason;
    final Object config=new Object();boolean localTextureShowcase,testCombatAiMode,guardiansEnabled=true,shielded;
    long tentacleActiveLastNanos,nextTentacleTemporaryTick,eventTickCounter;
    static final long TENTACLE_TEMPORARY_INTERVAL_TICKS=160;
    final Map<UUID,Long> tentacleNextAttackTick=new HashMap<>();
    record GuardianStrike(KaguneGuardianFightPolicy.Attack attack, float facing, Set<UUID> contacts) {}
    final Map<UUID,GuardianStrike> guardianStrikes=new HashMap<>();
    final Map<UUID,Integer> guardianAttackCounts=new HashMap<>();
    boolean tentacleGuardiansEnabled(){return guardiansEnabled;}
    List<Player> activeBossParticipants(){return List.of(new Player());}
    void advanceTentacleActiveClock(){}
    void clearTentacles(String reason){throw new AssertionError("whole-role cleanup: "+reason);}
    void resetTentacleGuardianLedger(){tentacleGuardianHealth.clear();tentacleGuardianRespawnDeadlineMillis.clear();}
    boolean tentacleVulnerabilityOpen(){return false;}
    boolean tentacleGuardianShielded(){return shielded;}
    void reconcileGuardianShieldOrbit(LivingEntity b,boolean active){}
    Player chooseTentacleTarget(List<Player> p,Location l){return p.getFirst();}
    // A permanent guardian picks its own target; this probe exercises the
    // respawn/recovery ledger, so it hands back the first participant and lets
    // the real strike-start branch run.
    Player chooseGuardianStrikeTarget(List<Player> p,ItemDisplay d){return p.isEmpty()?null:p.getFirst();}
    // The respawn ledger does not model combat geometry; the real situational
    // policy is covered by test_end_rift_cocoon_contract.py.
    KaguneGuardianFightPolicy.Attack chooseGuardianAttack(
            ItemDisplay d,Player t,List<Player> p,int attacks){
        return KaguneGuardianFightPolicy.Attack.THRUST;
    }
    int tentacleAttackStaggerTicks(){return 10;}
    void setTentacleState(ItemDisplay d,TentacleAnimationPolicy.State s,UUID target){}
    GuardianRespawnRecoveryProbe(){tentacleController.begin(generation);}
    int eventScalePlayers(){return admitted;}
    boolean tentacleRespawnFrozen(){return tentacleDamageWindowEndsMillis>=0
            && tentacleActiveMillis<tentacleDamageWindowEndsMillis;}
    Location permanentTentacleLocation(int slot,int desired){return position;}
    boolean ownedBySession(Entity actor,UUID event,long gen){return true;}
    boolean isCurrentBossCarrier(LivingEntity entity){return entity==boss;}
    boolean isOfficialBoss(LivingEntity entity){return entity==boss;}
    // V7 §9.1: the four-phase Guardian has no seal entry; the key stays optional.
    static class BossRealHealthDamagePolicy { static class SealEntry { static final String KEY="boss-seal"; String encode(){return "";} } }
    BossRealHealthDamagePolicy.SealEntry bossSealEntry=null;
    // The shield-regeneration guard reads the admitted Last Seal guardians.
    boolean lastSealGuardiansAdmitted(){return false;}
    boolean settleLastSealEntry(LivingEntity entity){return true;}
    void tickLastSealBeatPresentation(LivingEntity entity){}
    boolean isBossCombatRuntimeActive(LivingEntity entity){return entity==boss && entity.valid && !entity.dead
            && (phase==EventPhase.BOSS_ACTIVE || testCombatAiMode);}
    boolean isOfficialEntity(Entity entity){return entity==boss;}
    boolean isTestBoss(LivingEntity entity){return false;}
    // The mobile Last Seal is not entered by this fixture (the boss starts in
    // LAST_SEAL combat), so the guard reads a null owner and stays false; the
    // sweep/ring cleanup seams still have to exist for the no-participant path.
    me.copimine.endevent.runtime.MobileLastSeal mobileLastSeal;
    boolean isMobileLastSeal(LivingEntity entity){
        return entity!=null && mobileLastSeal!=null
                && mobileLastSeal.owns(generation, entity.getUniqueId());
    }
    void stopMobileSweep(String reason){}
    void clearKaguneRingCast(String reason){}
    boolean isMobileSweepCarrier(UUID id){return false;}
    Logger getLogger(){return Logger.getAnonymousLogger();}
    double bossMaxHealth(LivingEntity b){return bossMaxHealthValue;}
    long tentacleDamageWindowMillis(){return 15_000L;}
    boolean saveStateSync(){saves++; return !saveFails;}
    void forcePhase(EventPhase state,String reason){phase=state; recoveryReason=reason;}
    void renderGuardianShieldBreak(LivingEntity b,boolean broken){if(broken)breaks++;}
    Object coreBlockTopLocation(){return null;}
    void publishSealCocoon(LivingEntity b){}
    void playCocoonShatter(LivingEntity b,Object floor){}
    void clearGuardianShieldOrbit(String reason){}
    void tickTentacle(ItemDisplay display,TentacleController.VisualState state,List<Player> participants){temporaryTicks++;}
    // Client-side gaze tracking is not part of the respawn ledger contract.
    void trackPermanentKaguneTarget(ItemDisplay display,List<Player> participants){}
    ItemDisplay spawnTentacle(LivingEntity b,Location p,boolean temporary,int slot,Object target){
        spawnAttempts++; if(failSpawn)return null;
        var display=new ItemDisplay(); var hitbox=new LivingEntity();
        ownedEntities.put(display.id,display); ownedEntities.put(hitbox.id,hitbox);
        tentacleHitboxesByDisplay.put(display.id,hitbox.id);
        tentacleDisplaysByHitbox.put(hitbox.id,display.id);
        tentacleController.register(generation,display.id,false,slot,0);
        tentacleGuardianHealth.put(slot,60.0); spawned++; return display;
    }
    void updateTentacleGuardianHealthVisual(ItemDisplay display,double hp,double max){
        ((LivingEntity)ownedEntities.get(tentacleHitboxesByDisplay.get(display.id))).hp=hp;
    }
    double tentacleMaxHealth(TentacleAnimationPolicy.Kind kind){return 60;}
    void removeTentacle(UUID id,String reason){tentacleController.remove(id); ownedEntities.remove(id);}
''' + methods + r'''
    static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
    public static void main(String[] args){
        var manual=new GuardianRespawnRecoveryProbe();
        manual.phase=EventPhase.COLLECTING;manual.testCombatAiMode=true;
        manual.tickCurrentTentacles(manual.boss);
        check(manual.spawned>0,"command-spawned LAST_SEAL must run its real guardian controller");
        check(manual.canStartPermanentGuardianCapture(), "a free siege slot permits a grab");
        manual.bossAbilityPhaseTicks = 240L;
        manual.eventTickCounter = 0L;
        check(!manual.canStartPermanentGuardianCapture(), "a due beam reserves its first opportunity");
        // A refused beam arms the shared back-off and yields the slot, so the
        // next grab runs instead of losing the tick to a beam that cannot fire.
        manual.bossChestBeamRetryAt = 30L + ChestBeamPolicy.REFUSAL_BACKOFF_TICKS;
        manual.eventTickCounter = 30L;
        check(manual.canStartPermanentGuardianCapture(), "a refused beam yields the slot to the next grab");
        manual.bossChestBeam = new Object();
        check(!manual.canStartPermanentGuardianCapture(), "an active beam owns the slot until it lands");
        manual.bossHazardReservationId=new Object();
        check(!manual.canStartPermanentGuardianCapture(), "a committed barrage and a new grab cannot overlap");
        var partial=new GuardianRespawnRecoveryProbe();
        partial.tentacleGuardianHealth.put(0,37.5);
        partial.ensurePermanentTentacles(partial.boss,1);
        check(partial.spawned==1 && partial.tentacleGuardianHealth.get(0)==37.5,
                "recreating a missing guardian healed the saved partial HP");
        var display=partial.tentacleController.states().values().iterator().next().entityId();
        var carrier=(LivingEntity)partial.ownedEntities.get(partial.tentacleHitboxesByDisplay.get(display));
        check(carrier.hp==37.5,"restored real carrier HP disagrees with the slot ledger");
        partial.admitted=10; partial.online=2;
        // Master contract 17.1 replaced the retired 2-4-5 ladder with the
        // six-to-eight cocoon. A ten-player encounter therefore owes SEVEN
        // defenders; the point of this check is unchanged - the count follows
        // the ADMITTED roster, not the two players currently online.
        check(partial.permanentTentacleTarget(false)==7,
                "disconnecting players removed slots from the admitted ten-player encounter");

        var deferred=new GuardianRespawnRecoveryProbe();
        deferred.tentacleGuardianHealth.put(0,0.0);
        deferred.tentacleGuardianRespawnDeadlineMillis.put(0,90_000L);
        deferred.tentacleDamageWindowEndsMillis=100_000L;
        deferred.tentacleActiveMillis=85_000L;
        deferred.ensurePermanentTentacles(deferred.boss,1);
        check(deferred.position.world.warnings==0 && deferred.spawned==0,
                "deferred guardian warned fifteen seconds before actual appearance");
        deferred.tentacleActiveMillis=95_000L; deferred.ensurePermanentTentacles(deferred.boss,1);
        check(deferred.position.world.warnings==1 && deferred.spawned==0,
                "effective respawn must warn at 95 seconds");
        deferred.tentacleActiveMillis=99_999L; deferred.ensurePermanentTentacles(deferred.boss,1);
        check(deferred.spawned==0,"guardian appeared before vulnerability grace ended");
        deferred.tentacleActiveMillis=100_000L; deferred.ensurePermanentTentacles(deferred.boss,1);
        check(deferred.spawned==1 && !deferred.tentacleGuardianRespawnDeadlineMillis.containsKey(0),
                "guardian failed to appear after a full effective warning");

        var failed=new GuardianRespawnRecoveryProbe(); failed.failSpawn=true;
        failed.tentacleGuardianHealth.put(0,0.0);
        failed.tentacleGuardianRespawnDeadlineMillis.put(0,90_000L);
        failed.tentacleGuardianWarnedSlots.add(0); failed.tentacleActiveMillis=90_000L;
        for(int i=0;i<4;i++)failed.ensurePermanentTentacles(failed.boss,1);
        check(failed.spawnAttempts==3 && failed.phase==EventPhase.RECOVERY_REQUIRED,
                "failed guardian spawns retried forever instead of bounded recovery");
        check(failed.tentacleGuardianRespawnDeadlineMillis.get(0)==90_000L
                        && failed.tentacleGuardianHealth.get(0)==0.0,
                "failed spawn removed the death receipt or invented a living guardian");

        var deaths=new GuardianRespawnRecoveryProbe();
        deaths.tentacleGuardianHealth.put(0,0.0); deaths.tentacleGuardianHealth.put(1,12.0);
        deaths.guardianDeaths.markAlive(0);deaths.guardianDeaths.markAlive(1);
        deaths.guardianDeaths.recordDeath(0);
        check(!deaths.allTentacleGuardiansDefeated(2),"missing live actor was counted as killed");
        deaths.tentacleGuardianHealth.put(1,0.0);
        check(!deaths.allTentacleGuardiansDefeated(2),"zero HP without a legal death receipt counted");
        deaths.guardianDeaths.recordDeath(1);
        check(deaths.tentacleGuardianRespawnDeadlineMillis.isEmpty(),"permanent death needs no timer");
        check(deaths.allTentacleGuardiansDefeated(2),"permanent legal kills failed to break the cocoon without respawn deadlines");
        check(!deaths.allTentacleGuardiansDefeated(3),"missing initial slot was counted as dead");
        check(deaths.commitTentacleGuardianDeathWindow(deaths.boss,2)
                        && deaths.saves==1 && deaths.breaks==1,
                "legal all-defender deaths did not durably commit before shield-break effects");
        check(deaths.commitTentacleGuardianDeathWindow(deaths.boss,2)
                        && deaths.saves==1 && deaths.breaks==1,
                "the same death set committed or played the break twice");
        var saveFailure=new GuardianRespawnRecoveryProbe();
        saveFailure.tentacleGuardianHealth.put(0,0.0);
        saveFailure.guardianDeaths.markAlive(0);saveFailure.guardianDeaths.recordDeath(0);
        saveFailure.saveFails=true;
        check(!saveFailure.commitTentacleGuardianDeathWindow(saveFailure.boss,1)
                        && saveFailure.phase==EventPhase.RECOVERY_REQUIRED && saveFailure.breaks==0,
                "failed durable commit published successful shield-break effects");

        deaths.tentacleGuardianRegenerationDisabledGeneration=deaths.generation;
        deaths.tentacleDamageWindowEndsMillis=15_000L; deaths.tentacleActiveMillis=30_000L;
        var encoded=new HashMap<String,String>(); deaths.encodeTentacleGuardianState(encoded);
        var restored=new GuardianRespawnRecoveryProbe(); restored.restoreTentacleGuardianState(encoded);
        check(restored.tentacleGuardianRegenerationDisabled(),"restart forgot permanent regeneration ban");
        check(restored.tentacleDamageWindowEndsMillis==0L,"restart refilled an already expired grace");
        var heal=new EntityRegainHealthEvent(restored.boss); restored.onBossGuardianRegeneration(heal);
        check(heal.cancelled,"respawned defenders re-enabled boss regeneration");
        heal=new EntityRegainHealthEvent(new LivingEntity()); restored.onBossGuardianRegeneration(heal);
        check(!heal.cancelled,"guardian healing ban leaked to an unrelated entity");
        restored.generation++;
        heal=new EntityRegainHealthEvent(restored.boss); restored.onBossGuardianRegeneration(heal);
        check(!heal.cancelled,"old generation healing ban leaked into a new encounter");
        var disabled=new GuardianRespawnRecoveryProbe();
        disabled.spawnTentacle(disabled.boss,disabled.position,false,0,null);
        var small=new ItemDisplay(); disabled.ownedEntities.put(small.id,small);
        disabled.tentacleController.register(disabled.generation,small.id,
                TentacleAnimationPolicy.Kind.SMALL,9,0);
        disabled.guardiansEnabled=false;
        disabled.tickCurrentTentacles(disabled.boss);
        check(disabled.tentacleController.permanentCount()==0
                        && disabled.tentacleController.state(small.id)!=null && disabled.temporaryTicks==1,
                "disabling defensive guardians removed or froze the independent small summon role");

        // Spec 6.4: only living shields may heal, and only up to the generation cap.
        var regen=new GuardianRespawnRecoveryProbe();
        regen.bossMaxHealthValue=1_000.0; regen.boss.hp=100.0;
        regen.tickGuardianProtectedRegeneration(regen.boss);
        check(regen.boss.hp==100.0,"the boss healed with zero living guardian shields");
        regen.shielded=true;
        regen.tickGuardianProtectedRegeneration(regen.boss);
        check(regen.boss.hp>100.0 && regen.boss.hp<=110.0,
                "guardian-protected regeneration did not restore a small readable step");
        check(regen.tentacleGuardianRegenerationGranted>0.0,
                "granted regeneration was not accumulated for the cap");
        regen.tentacleGuardianRegenerationNextStepMillis=0L;
        regen.tentacleGuardianRegenerationDisabledGeneration=regen.generation;
        double before=regen.boss.hp;
        regen.tickGuardianProtectedRegeneration(regen.boss);
        check(regen.boss.hp==before,
                "regeneration resumed after the all-guardians-dead ban for this generation");
        var capped=new GuardianRespawnRecoveryProbe();
        capped.bossMaxHealthValue=1_000.0; capped.boss.hp=10.0; capped.shielded=true;
        capped.tentacleGuardianRegenerationGranted=250.0;
        capped.tickGuardianProtectedRegeneration(capped.boss);
        check(capped.boss.hp==10.0,"regeneration ignored the 25% generation cap");
        var notSeal=new GuardianRespawnRecoveryProbe();
        notSeal.bossMaxHealthValue=1_000.0; notSeal.boss.hp=100.0; notSeal.shielded=true;
        notSeal.bossPhase=BossPhase.OVERLOAD;
        notSeal.tickGuardianProtectedRegeneration(notSeal.boss);
        check(notSeal.boss.hp==100.0,"regeneration ran outside the LAST_SEAL phase");
    }
}
''', encoding="utf-8")
    classes = [SOURCES / ("me/copimine/endevent/" + name + ".java") for name in (
        "domain/TentacleGuardianPolicy", "domain/TentacleScalingPolicy",
        "domain/TentacleAnimationPolicy", "domain/BossPhase", "runtime/TentacleController",
        "domain/GuardianRegenerationPolicy", "domain/GuardianDeathLedger",
        "domain/KaguneCocoonGuardianPolicy", "domain/KaguneGuardianFightPolicy",
        "domain/CocoonFallPolicy", "domain/BossFinalSealAnchorPolicy",
        "domain/EndRiftAiPolicy",
        "domain/SmallKaguneSpawnPolicy", "domain/SmallKaguneCadence",
        "runtime/MobileLastSeal", "domain/BossAnimationId", "domain/ChestBeamPolicy", "domain/BossCastTimelinePolicy",
    )]
    result = subprocess.run(["javac", "-encoding", "UTF-8", "-d", str(tmp_path),
                             *map(str, classes), str(probe)], capture_output=True, text=True)
    assert result.returncode == 0, result.stdout + result.stderr
    result = subprocess.run(["java", "-cp", str(tmp_path), "GuardianRespawnRecoveryProbe"],
                            capture_output=True, text=True)
    assert result.returncode == 0, result.stdout + result.stderr

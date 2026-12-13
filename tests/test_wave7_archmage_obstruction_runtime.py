"""Ordinary cover/blocked summon geometry must not deadlock or abort named trials."""
from pathlib import Path
import subprocess

import pytest

from tests.test_wave7_named_trial_warning_audio_runtime import extract_method

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "copimine-end-event/src/me/copimine/endevent/CopiMineEndEvent.java"


def compile_probe(directory, name, body, extra_sources=()):
    path = directory / (name + ".java")
    path.write_text(body, encoding="utf-8")
    result = subprocess.run(["javac", "-encoding", "UTF-8", "-d", str(directory),
                             *map(str, extra_sources), str(path)],
                            capture_output=True, text=True, encoding="utf-8", errors="replace", timeout=30)
    assert result.returncode == 0, result.stdout + result.stderr
    return directory, name


def run_probe(probe, scenario):
    directory, name = probe
    result = subprocess.run(["java", "-cp", str(directory), name, scenario], capture_output=True,
                            text=True, encoding="utf-8", errors="replace", timeout=15)
    assert result.returncode == 0, result.stdout + result.stderr


@pytest.fixture(scope="module")
def resolve_probe(tmp_path_factory):
    directory = tmp_path_factory.mktemp("archmage-cover-runtime")
    source = SOURCE.read_text(encoding="utf-8")
    method = "\n".join(extract_method(source, signature) for signature in (
        "private static boolean isCommittedArchmageArea(",
        "private boolean resolveNamedTrialAttack(",
    ))
    return compile_probe(directory, "ArchmageCoverProbe", r'''
public class ArchmageCoverProbe {
void renderWave7AbilityEffect(Object a,Object b,String c){}
    static class Wave7NamedTrialActorPolicy {
        enum Attack { NONE, MARKSMAN_QUICK_SHOT, MARKSMAN_HEAVY_SHOT, MARKSMAN_SPREAD_SHOT,
            MARKSMAN_SUPPORT, MARKSMAN_PAIRED_CROSSFIRE, MARKSMAN_SKY_HAIL, ARCHMAGE_FANGS, ARCHMAGE_SPEAR,
            ARCHMAGE_STEP, ARCHMAGE_BEAM, ARCHMAGE_CIRCLE, ARCHMAGE_CROWN, ARCHMAGE_REPULSE,
            NONE_INTERNAL }
    }
    enum Particle { HAPPY_VILLAGER }
    static class Location { Location add(double x,double y,double z){return this;} }
    static class LivingEntity {
        double hp=100;
        double getMaxHealth(){return 200;}double getHealth(){return hp;}void setHealth(double hp){this.hp=hp;}
        Location getLocation(){return new Location();}Location getEyeLocation(){return new Location();}
    }
    static class Player extends LivingEntity {}
    boolean visible=false,eligible=true;int steps,attacks;
    boolean isCurrentRealitySplitTrialTarget(LivingEntity a,Player p){return eligible;}
    boolean hasNamedTrialLineOfSight(Location a,Location b){return visible;}
    // The strike axis comes from the frozen aim; this probe has no lock ledger,
    // so the authored fallback (the target's eye) is what production would use.
    Location namedTrialAim(LivingEntity a,Player p){return p.getEyeLocation();}
    boolean launchNamedTrialArrow(LivingEntity a,Player t,Wave7NamedTrialActorPolicy.Attack x,float s,float spread,boolean g,boolean spear){attacks++;return true;}
    // One fan of the real spread burst: the production method fires
    // MARKSMAN_ARROWS_PER_FAN arrows per fan, so the probe counts them.
    boolean launchMarksmanFan(LivingEntity a,Player t,Wave7NamedTrialActorPolicy.Attack x,int fan){attacks+=8;return true;}
    boolean spawnNamedTrialFangs(LivingEntity a,Player t,Wave7NamedTrialActorPolicy.Attack x){attacks++;return true;}
    boolean stepNamedTrialArchmage(LivingEntity a,Player p,int c){steps++;return true;}
    void resolveNamedTrialBeam(LivingEntity a,Player p,int c){attacks++;}
    boolean spawnNamedTrialFangCircle(LivingEntity a,Wave7NamedTrialActorPolicy.Attack x){attacks++;return true;}
    boolean beginNamedTrialFangCrown(LivingEntity a){attacks++;return true;}
    boolean resolveNamedTrialRepulse(LivingEntity a){attacks++;return true;}
    void spawnEventParticle(Location l,Particle p,int n,double x,double y,double z,double v){}
''' + method + r'''
    public static void main(String[] args){
        var p=new ArchmageCoverProbe();var actor=new LivingEntity();var target=new Player();
        var attack=Wave7NamedTrialActorPolicy.Attack.valueOf(args[0]);
        boolean area = attack==Wave7NamedTrialActorPolicy.Attack.ARCHMAGE_CIRCLE
            || attack==Wave7NamedTrialActorPolicy.Attack.ARCHMAGE_CROWN
            || attack==Wave7NamedTrialActorPolicy.Attack.ARCHMAGE_REPULSE;
        boolean cast=p.resolveNamedTrialAttack(actor,area?null:target,attack,0);
        if(attack==Wave7NamedTrialActorPolicy.Attack.ARCHMAGE_STEP){
            if(!cast||p.steps!=1)throw new AssertionError("Step must reach its safe relocation checks under cover");
        }else if(area){
            if(!cast||p.attacks!=1)throw new AssertionError("Committed area must release against its lock without a live target");
        }else if(cast||p.attacks!=0||p.steps!=0)throw new AssertionError("Cover must refuse direct damage without a successful cast");
    }
}
''')


@pytest.mark.parametrize("attack", ["ARCHMAGE_STEP", "ARCHMAGE_FANGS", "ARCHMAGE_SPEAR", "ARCHMAGE_BEAM", "MARKSMAN_QUICK_SHOT",
                                    "ARCHMAGE_CIRCLE", "ARCHMAGE_CROWN", "ARCHMAGE_REPULSE"])
def test_cover_blocks_damage_but_not_safe_tactical_step(resolve_probe, attack):
    run_probe(resolve_probe, attack)


@pytest.fixture(scope="module")
def fangs_probe(tmp_path_factory):
    directory = tmp_path_factory.mktemp("archmage-fangs-runtime")
    source = SOURCE.read_text(encoding="utf-8")
    # The fang cast became a GROUP cast (user request: minibosses work the group),
    # so the probe must also slice the per-victim line painter. The victim
    # chooser stays out of the probe: the test's subject is the spawn/rollback
    # transaction, not target selection, and the probe supplies one victim.
    method = "\n".join(extract_method(source, signature) for signature in (
        "private boolean spawnNamedTrialFangs(", "private FangLineOutcome spawnFangLine(",
        # The guardian rebuild resolves a fang cast from the marks frozen at the
        # telegraph, so the probe executes the real lock writer instead of
        # inventing a victim list the production cast would never read.
        "private void lockNamedTrialAim(",
        "private boolean tagNamedTrialProjectile("))
    # Replace only the API type's qualification, not any production branch.
    method = method.replace("org.bukkit.entity.EvokerFangs", "EvokerFangs")
    method = method.replace("me.copimine.endevent.runtime.wave7.Wave7AdmissionRuntimeAdapter.Decision", "Decision")
    return compile_probe(directory, "ArchmageFangsProbe", r'''
import java.util.*;
import me.copimine.endevent.domain.ArchmageV5CombatPolicy;
public class ArchmageFangsProbe {
    static class Wave7NamedTrialActorPolicy { enum Attack { ARCHMAGE_FANGS } }
    enum EntityType { EVOKER_FANGS }
    static class Vector {
        double x,y,z;Vector(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
        double getX(){return x;}double getZ(){return z;}
        public Vector clone(){return new Vector(x,y,z);}Vector multiply(double m){x*=m;y*=m;z*=m;return this;}
    }
    static class Location {
        double x,y,z;Location(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
        double getY(){return y;}void setY(double y){this.y=y;}
        public Location clone(){return new Location(x,y,z);}Location add(Vector v){x+=v.x;y+=v.y;z+=v.z;return this;}
    }
    static class Type<T>{}
    static class PersistentDataType {
        static final Type<String> STRING=new Type<>();static final Type<Integer> INTEGER=new Type<>();
        static final Type<Byte> BYTE=new Type<>();static final Type<Long> LONG=new Type<>();
    }
    static class Data {final Map<Object,Object> values=new HashMap<>();<T>void set(Object k,Type<T>t,T v){values.put(k,v);}}
    static class Entity {
        final UUID id=UUID.randomUUID();final Data data=new Data();boolean valid=true,removed;
        UUID getUniqueId(){return id;}boolean isValid(){return valid&&!removed;}
        Data getPersistentDataContainer(){return data;}void remove(){removed=true;}
    }
    static class Projectile extends Entity {}
    static class LivingEntity extends Entity {
        final World world;LivingEntity(World w){world=w;}World getWorld(){return world;}
        Location getLocation(){return new Location(0,70,0);}Location getEyeLocation(){return new Location(0,71.6,0);}
    }
    static class Player extends LivingEntity {Player(World w){super(w);}}
    static class EvokerFangs extends Entity {void setOwner(LivingEntity actor){}}
    static class World {
        final Map<UUID,Entity> spawned=new LinkedHashMap<>();
        int spawns,cancelledAt;
        Entity spawnEntity(Location at,EntityType type){var f=new EvokerFangs();if(++spawns==cancelledAt)f.valid=false;spawned.put(f.id,f);return f;}
    }
    static class Scheduler {int tasks;void runTaskLater(Object plugin,Runnable callback,long ticks){tasks++;}}
    static class Bukkit {
        static final Scheduler scheduler=new Scheduler();
        static final Set<Player> players=new LinkedHashSet<>();
        static Scheduler getScheduler(){return scheduler;}
        // The fang cast resolves its victims from the frozen aim marks through
        // Bukkit.getPlayer, exactly like production.
        static Player getPlayer(UUID id){return players.stream()
            .filter(p->p.id.equals(id)).findFirst().orElse(null);}
    }
    enum Decision { ALLOW }
    static class Admission {Decision launch(UUID projectile,UUID actor){return Decision.ALLOW;}}
    class Chambers {
        boolean owns(long generation){return true;}
        boolean assignEntity(long generation,UUID entity,int chamber){return !(tagFailure&&++assignments==2);}
    }
    final World world=new World();int checks,assignments;int blockedAt;boolean tagFailure;
    final UUID eventId=UUID.randomUUID();
    java.util.logging.Logger getLogger(){return java.util.logging.Logger.getLogger("ArchmageFangsProbe");}
    final long generation=7L;final Chambers realitySplitChamberController=new Chambers();
    final Admission wave7Admission=new Admission();final Set<UUID> realitySplitTrialEntityUuids=new HashSet<>();
    final Object keyTrialRole="role",keyTrialIndex="index",keyChamberId="chamber";
    static final String EVENT_KIND_REALITY_SPLIT_OBJECTIVE="objective";
    Object namedTrialProjectileMarkerKey(){return "marker";}Object namedTrialProjectileSourceKey(){return "source";}
    Object namedTrialProjectileAttackKey(){return "attack";}Object namedTrialProjectileExpiryKey(){return "expiry";}
    int readInt(Entity e,Object key,int fallback){return 0;}String readString(Entity e,Object key){return "RIFT_ARCHMAGE";}
    boolean isNamedRealitySplitActor(Entity e){return e.isValid();}void tag(Entity e,String kind,int wave,boolean official){}
    boolean isCurrentRealitySplitTrialTarget(LivingEntity a,Player p){return true;}
    boolean hasNamedTrialLineOfSight(Location a,Location b){return true;}
    Vector horizontalDirection(Location a,Location b){return new Vector(1,0,0);}
    boolean isSafeCombatEntityLocation(Location l,LivingEntity a){return ++checks!=blockedAt;}
    // --- named-trial aim lock -------------------------------------------------
    // Production resolves a fang cast from the marks frozen at the telegraph, so
    // the probe reproduces that ledger: a cast with no lock spawns no fangs, and a
    // lock names exactly the victims whose lines are painted.
    record TrialAimLock(long generation,UUID event,long cast,Location point,
            Map<UUID,Location> fangMarks,Location floor,Location casterOrigin){}
    final Map<UUID,TrialAimLock> trialAimLocks=new HashMap<>();
    final Map<UUID,Wave7NamedTrialActorPolicy.Attack> trialLastCast=new HashMap<>();
    Location trialLead(LivingEntity actor,Player target,Wave7NamedTrialActorPolicy.Attack attack){
        return target.getEyeLocation().clone();
    }
    Location lockedTrialFloor(Player target,Wave7NamedTrialActorPolicy.Attack attack){
        return target.getLocation().clone();
    }
    Location namedTrialAim(LivingEntity a,Player p){
        TrialAimLock lock=trialAimLocks.get(a.getUniqueId());
        return lock!=null?lock.point().clone():p.getEyeLocation();
    }
    // Copied verbatim from production: the probe compiles a slice of the real
    // method bodies, so every type they mention must exist here.
    enum FangLineOutcome { PAINTED, MISSED, BROKEN_OWNERSHIP }
    static final double ARCHMAGE_FANG_RANGE=14.0D;
    static final int ARCHMAGE_FANG_MAX_TARGETS=6;
    // Deterministic single victim: the group-selection policy has its own test.
    List<Player> namedTrialGroupVictims(LivingEntity a,Player primary,double range,int max){return List.of(primary);}
    void removeRealitySplitTrialEntity(UUID id,String reason){Entity e=world.spawned.get(id);if(e!=null)e.remove();realitySplitTrialEntityUuids.remove(id);}
''' + method + r'''
    public static void main(String[] args){
        var p=new ArchmageFangsProbe();String mode=args[0];
        p.blockedAt=mode.equals("blocked-first")?1:mode.equals("blocked-second")?2:0;
        p.world.cancelledAt=mode.equals("cancelled-first")?1:mode.equals("cancelled-second")?2:0;
        p.tagFailure=mode.equals("broken-ownership");
        var actor=new LivingEntity(p.world);var target=new Player(p.world);
        Bukkit.players.add(target);
        // The telegraph freezes the victim set; the cast paints the lines frozen
        // there. Without that lock production refuses to spawn anything, so the
        // probe arms it through the real writer.
        p.lockNamedTrialAim(actor,target,Wave7NamedTrialActorPolicy.Attack.ARCHMAGE_FANGS,0L);
        boolean handled=p.spawnNamedTrialFangs(actor,target,Wave7NamedTrialActorPolicy.Attack.ARCHMAGE_FANGS);
        long live=p.world.spawned.values().stream().filter(Entity::isValid).count();
        if(mode.startsWith("blocked")||mode.startsWith("cancelled")){
            if(handled)throw new AssertionError("Blocked/cancelled fang spawn must not consume a successful cast");
            if(live!=0||!p.realitySplitTrialEntityUuids.isEmpty())throw new AssertionError("Partial fang cast must roll back all actors and ownership");
        }else if(mode.equals("broken-ownership")){
            if(handled||live!=0||!p.realitySplitTrialEntityUuids.isEmpty())throw new AssertionError("Failed actor ownership must still fail closed and roll back");
        }else if(!handled||live!=3||p.realitySplitTrialEntityUuids.size()!=3)throw new AssertionError("Unobstructed cast must create exactly three owned fangs");
        // The cast became a GROUP cast, so a successful line is painted once per
        // reachable victim; the probe supplies exactly one victim.
    }
}
''', extra_sources=[SOURCE.parent / "domain/ArchmageV5CombatPolicy.java"])


@pytest.mark.parametrize("scenario", ["blocked-first", "blocked-second", "cancelled-first", "cancelled-second", "normal", "broken-ownership"])
def test_blocked_fangs_resolve_as_safe_miss_without_aborting_wave(fangs_probe, scenario):
    run_probe(fangs_probe, scenario)

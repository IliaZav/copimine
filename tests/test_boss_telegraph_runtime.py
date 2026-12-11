"""Execute the production scheduler, rather than merely checking marker constants."""
from pathlib import Path
import subprocess
import pytest
from tests.test_end_rift_death_item_integrations import extract

ROOT = Path(__file__).resolve().parents[1]


@pytest.fixture(scope="module")
def telegraph_probe(tmp_path_factory):
    out = tmp_path_factory.mktemp("boss-telegraph")
    source = (ROOT / "copimine-end-event/src/me/copimine/endevent/CopiMineEndEvent.java").read_text(encoding="utf-8")
    methods = "\n".join(extract(source, sig) for sig in ["boolean telegraphBossSpell(",
                                             "int spellTelegraphTicks(",
                                             # V7-83: the beam owns its timeline, so the
                                             # dispatcher charge comes from the shared policy
                                             # and the resolve stage is marked as self-staged.
                                             "static boolean ownsResolvedTimeline(",
                                             "int dispatcherTelegraphTicks(",
                                             # The authored boss signature is spliced in with the
                                             # telegraph it belongs to, so the probe exercises the
                                             # real code path and not a stand-in.
                                             "void renderAuthoredBossTelegraph(Location origin,",
                                             # The scheduler records the accepted target and reads
                                             # the fury gate, so both have to resolve for real.
                                             "boolean isCurrentBossMeleeFury("])
    java = out / "BossTelegraphRuntimeProbe.java"
    java.write_text(r'''
import java.util.*;
import me.copimine.endevent.domain.*;
public class BossTelegraphRuntimeProbe {
    enum EventPhase {BOSS_ACTIVE,VICTORY_PROCESSING}
    enum Particle {DRAGON_BREATH,CRIT,REVERSE_PORTAL,DUST,END_ROD;
        static class DustOptions {DustOptions(Color c,float size){}}}
    static class Vector {double x,y,z;Vector(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
        public Vector clone(){return new Vector(x,y,z);}Vector normalize(){double l=Math.sqrt(x*x+y*y+z*z);if(l>0){x/=l;y/=l;z/=l;}return this;}
        double length(){return Math.sqrt(x*x+y*y+z*z);}double lengthSquared(){return x*x+y*y+z*z;}
        Vector multiply(double k){x*=k;y*=k;z*=k;return this;}Vector add(Vector o){x+=o.x;y+=o.y;z+=o.z;return this;}
        Vector subtract(Vector o){x-=o.x;y-=o.y;z-=o.z;return this;}void setY(double v){y=v;}double getX(){return x;}double getZ(){return z;}}
    static class Color {int rgb;Color(int r,int g,int b){rgb=(r<<16)|(g<<8)|b;}static Color fromRGB(int v){return new Color((v>>16)&0xFF,(v>>8)&0xFF,v&0xFF);}}
    static class Location {double x,y,z;final World world=new World();World getWorld(){return world;}Location(){}Location(double x,double y,double z){this.x=x;this.y=y;this.z=z;}Location(World w,double x,double y,double z){this.x=x;this.y=y;this.z=z;}
        public Location clone(){return new Location(x,y,z);}float getYaw(){return 0;}
        Location add(double dx,double dy,double dz){x+=dx;y+=dy;z+=dz;return this;}
        Location add(Vector v){x+=v.x;y+=v.y;z+=v.z;return this;}
        Vector toVector(){return new Vector(x,y,z);}}
    static class LivingEntity {final UUID id=UUID.randomUUID();UUID getUniqueId(){return id;}boolean isValid(){return true;}boolean isDead(){return false;}Location getLocation(){return new Location();}
        final World world=World.SHARED_WORLD;World getWorld(){return world;}}
    static class Player {final UUID id=UUID.randomUUID();UUID getUniqueId(){return id;}Location getLocation(){return new Location();}
        final World world=World.SHARED_WORLD;World getWorld(){return world;}boolean isOnline(){return true;}
        void playSound(Location l,Sound s,SoundCategory c,float v,float pitch){}
        Player p(){return this;}
        void spawnParticle(Particle p,Location l,int count,double x,double y,double z,double extra){}
        void spawnParticle(Particle p,Location l,int count,double x,double y,double z,double extra,Particle.DustOptions dust){}}
    static class BukkitTask {boolean cancelled;final Runnable callback;final long delay,period;
        BukkitTask(Runnable r,long d,long p){callback=r;delay=d;period=p;}void cancel(){cancelled=true;}boolean isCancelled(){return cancelled;}}
    static class Scheduler {int tick;BukkitTask task;
        BukkitTask runTaskTimer(Object plugin,Runnable r,long delay,long period){task=new BukkitTask(r,delay,period);return task;}
        void advance(){tick++;long first=Math.max(1,task.delay);if(!task.cancelled&&tick>=first&&(tick-first)%task.period==0)task.callback.run();}}
    static class Bukkit {static Scheduler scheduler;static Scheduler getScheduler(){return scheduler;}}
    static class World {static final World SHARED_WORLD=new World();}
    enum Sound {ENTITY_WARDEN_NEARBY_CLOSE,ENTITY_EVOKER_PREPARE_ATTACK}
    static class BossSpellPresentationEffects {static void frame(Location at,Vector axis,List<BossSpellGeometryPolicy.Point> points,int rgb,List<Player> viewers,java.util.function.BiPredicate<Player,Location> allowed){}
        static void frame(Location at,Vector axis,List<BossSpellGeometryPolicy.Point> points,int rgb,BossSpellVisualCompositionPolicy.Composition composition,double progress,List<Player> viewers,java.util.function.BiPredicate<Player,Location> allowed){}}
    static final double VOID_MARK_RADIUS_BLOCKS=3;
    Location coreCombatAnchorLocation(){return new Location();}
    enum SoundCategory {HOSTILE}
    static class Registry {boolean owns(long g){return g==7;}}
    record Config(){int bossSpellTelegraphTicks(){return 20;}int bossRecentTargetMemory(){return 3;}}
    final Config config=new Config();final Registry taskRegistry=new Registry();
    // Cast locomotion suppression is released on every terminal cast path; the
    // probe counts releases instead of modelling AI locomotion.
    int releases;
    void releaseBossCastMobility(LivingEntity b,String reason){releases++;}
    // Rage combos open on a tick cadence scoped to one generation.
    long rageComboGeneration=-1L,rageComboNextTick;
    // The scheduler records the accepted target for the fairness ledger, so the
    // probe uses the real selector rather than a stand-in.
    final me.copimine.endevent.domain.BossSpellTargetSelector bossSpellTargets=
            new me.copimine.endevent.domain.BossSpellTargetSelector();
    // Fury is a Cocoon Fall state; the probe pins it off so the fury branch of
    // the scheduler stays dormant while the release markers are measured.
    BossPhase bossPhase=BossPhase.LAST_SEAL;long cocoonFallGeneration=-1L;
    CocoonFallPolicy.Stage cocoonFallStage=CocoonFallPolicy.Stage.COCOONED;
    final LivingEntity boss=new LivingEntity();final Player target=new Player();
    UUID bossUuid=boss.id;String eventId="event";long generation=7,bossCastSequence,bossCastDeadlineMillis;
    // The scheduler opens a fury chain when the boss is in its final melee
    // fury; the real runtime object is used so the branch compiles and behaves
    // exactly as in production, and stays dormant because fury is off above.
    final me.copimine.endevent.runtime.BossFuryComboRuntime bossFuryCombo=
            new me.copimine.endevent.runtime.BossFuryComboRuntime();
    long eventTickCounter=1L;int bossSpellCursor;
    EventPhase phase=EventPhase.BOSS_ACTIVE;BossAbilityState bossAbilityState=BossAbilityState.NONE;
    boolean testCombatAiMode;float bossCastLockedYaw;BukkitTask bossCastTask;int impacts,impactTick,particles;
    boolean isTestBoss(LivingEntity b){return false;}
    void releaseBossHazardReservation(String reason){}
    void clearBossSpellModels(){}
    void holdBossCastPosition(LivingEntity b){}
    // Specification 7.1.1: the chest beam claims the fixed Core stand point
    // before the aim lock. This probe measures the release marker, so the
    // bounded relocation is stubbed as a successful Core claim while the real
    // telegraph body runs; the refusal path is covered by the static guard.
    boolean stageBossForChestBeam(LivingEntity b){return true;}
    // Specification 7.1.3 / 9H.02: the aim-lock snapshot and the preview rails
    // are stubbed here. This probe measures the release marker of the non-beam
    // spells; the real snapshot geometry is covered by the static guard.
    java.util.List<ChestBeamPolicy.Aim> bossChestBeamLockedAims=new java.util.ArrayList<>();
    Location bossChestBeamLockedChest;long bossChestBeamLockedGeneration=-1L;
    boolean lockChestBeamAims(LivingEntity b){return true;}
    void renderChestBeamLaneRails(Location chest,java.util.List<ChestBeamPolicy.Aim> aims,int hue,int tick){}
    void playBossSpellModel(LivingEntity b,String id,Location at,int ticks,boolean follow){}
    void aimBossCastAt(LivingEntity b,Location l){}
    // Physical-delivery spells freeze their aim at the authored lock tick. The
    // probe measures the release marker, so the target is accepted and the
    // muzzle/torso helpers resolve to the caster/target positions; the real
    // snapshot geometry is covered by its own static guard.
    boolean isCombatTarget(Player p){return true;}
    Location bossTargetTorso(Player p){return p.getLocation();}
    Location bossProjectileMuzzle(LivingEntity b,EndRiftAiPolicy.BossSpell s,Location aim){return b.getLocation();}
    void renderBossProjectileAim(LivingEntity b,EndRiftAiPolicy.BossSpell s,Location aim){}
    String bossTelegraphAnimation(EndRiftAiPolicy.BossSpell s){return s.id();}
    String bossCueId(String s,BossVisualCuePolicy.CueStage stage){return s;}
    void sendBossAnimationVisualUpdate(LivingEntity b,String s){}
    void playBossVisualCue(LivingEntity b,String s,Location l,boolean f){}
    void spawnEventParticle(Object... args){particles++;}
    void renderSpellTelegraphVisual(LivingEntity b,Location l,String s,int tick,int duration){}
    java.util.List<Player> eventAudience(){return java.util.List.of();}
    boolean isEventParticleViewer(Player p,Location l){return false;}
    void spawnPatternRing(Player p,Location c,Vector a,Vector b,double r,int points,double phase,Particle particle){}
    void spawnPatternRing(Player p,Location c,Vector a,Vector b,double r,int points,double phase,Particle particle,Particle.DustOptions dust){}
    void spawnPatternSegment(Player p,Location s,Location e,Particle particle,Particle.DustOptions dust){}
    void spawnBossCueParticle(Player p,Location l,String id,int count,double sx,double sy,double sz,double extra){}
    Particle bossCueParticle(String id){return Particle.END_ROD;}
    Sound bossCueSound(String id){return Sound.ENTITY_WARDEN_NEARBY_CLOSE;}
    void executeBossSpell(LivingEntity b,Player t,Location l,EndRiftAiPolicy.BossSpell s,boolean f,long g){impacts++;impactTick=Bukkit.scheduler.tick;}
    void registerEncounterTask(BukkitTask t){}
    java.util.logging.Logger getLogger(){return java.util.logging.Logger.getAnonymousLogger();}
''' + methods + r'''
    static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
    public static void main(String[] args){
        var p=new BossTelegraphRuntimeProbe();Bukkit.scheduler=new Scheduler();
        var spell=EndRiftAiPolicy.BossSpell.valueOf(args[0]);int marker=p.spellTelegraphTicks(spell);
        p.telegraphBossSpell(p.boss,p.target,spell,false);
        for(int tick=1;tick<marker;tick++){Bukkit.scheduler.advance();check(p.impacts==0,"attack released before its authored marker");}
        Bukkit.scheduler.advance();check(p.impacts==1&&p.impactTick==marker,"attack did not release on its exact authored marker");
        Bukkit.scheduler.task.callback.run();check(p.impacts==1,"duplicate completed callback released the same attack twice");
        check(p.particles<=(marker+4)/5,"precise contact timing multiplied warning particle traffic");
    }
}
''', encoding="utf-8")
    result = subprocess.run(["javac", "-encoding", "UTF-8", "-sourcepath", str(ROOT / "copimine-end-event/src"), "-d", str(out), str(java),
        str(ROOT / "tools/minecraft-26.3/protocol/src/main/java/me/copimine/protocol/BossAnimationPlayback.java")], capture_output=True, text=True)
    assert result.returncode == 0, result.stdout + result.stderr
    return out


@pytest.mark.parametrize("spell", ["MELEE_SWIPE", "CHEST_STRIKE", "GROUND_SLAM", "RIFT_ARROWS"])
def test_boss_release_matches_the_actual_animation_marker(telegraph_probe, spell):
    result = subprocess.run(["java", "-cp", str(telegraph_probe), "BossTelegraphRuntimeProbe", spell], capture_output=True, text=True)
    assert result.returncode == 0, result.stdout + result.stderr

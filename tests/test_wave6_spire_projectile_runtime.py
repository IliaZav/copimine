"""Execute the Spire Harbinger's casts and Paper projectile collision adapter."""

import subprocess
from pathlib import Path

from tests.test_wave_navigation_adapter import extract

ROOT = Path(__file__).resolve().parents[1]
PACKAGE = ROOT / "copimine-end-event/src/me/copimine/endevent"


def test_spire_casts_release_physical_arrows_and_resolve_once(tmp_path):
    runtime = (PACKAGE / "runtime/RiftRamEncounter.java").read_text(encoding="utf-8")
    runtime = runtime.replace("    public ", "    private ")
    adapter = (PACKAGE / "CopiMineEndEvent.java").read_text(encoding="utf-8")
    adapter = adapter.replace("    public ", "    private ")
    methods = "\n".join(extract(runtime, signature) for signature in (
        "void tickSpireCast(List<Player> players)",
        "boolean fireBoneVolley(Location target, double[][] directions, double speed, double damage)",
        "boolean releaseSpireArrow(List<Arrow> volley, Location origin, Vector direction,",
        "boolean scheduleSkyHail(Location centre)", "Location hailLanding(Location centre, double[] offset)",
        "Location hailSpawn(Location landing)", "void releaseHailVolley(HailVolley volley)",
        "void releaseReservedHail(HailVolley volley)", "void spawnHailFlash(Location spawn)",
        "void resolveHailImpact(HailDrop drop, Location at, List<Player> players)",
        "boolean fireRuptureBolt(Location target)", "void tickRuptureBolts()",
        "boolean ownsSpireAreaProjectile(Arrow arrow)", "void spireProjectileImpact(Arrow arrow, Location at)",
        "boolean anchorInArena(Location at)", "boolean spireImpactCanHit(Location at, Player player, double radius)",
        "void detonateRupture(Location at, List<Player> players, RuptureBolt bolt)",
        "void traceSpireShot(Arrow arrow, int rgb)", "void tickSkeletonProjectiles()", "void cancelSkeletonProjectiles()",
    ))
    methods += "\n" + extract(adapter, "void onEventArrowHit(ProjectileHitEvent event)")
    probe = tmp_path / "SpireProjectileProbe.java"
    probe.write_text(PROBE.replace("{METHODS}", methods), encoding="utf-8")
    built = subprocess.run(
        ["javac", "-encoding", "UTF-8", "-d", str(tmp_path),
         str(PACKAGE / "domain/RiftRamPolicy.java"), str(PACKAGE / "domain/WaveSixPillarSkeletonPolicy.java"),
         str(probe)], capture_output=True, text=True,
    )
    assert built.returncode == 0, built.stderr
    ran = subprocess.run(["java", "-cp", str(tmp_path), "SpireProjectileProbe"],
                         capture_output=True, text=True)
    assert ran.returncode == 0, ran.stderr


PROBE = r'''
import java.util.*;
import me.copimine.endevent.domain.WaveSixPillarSkeletonPolicy;
import me.copimine.endevent.domain.WaveSixPillarSkeletonPolicy.*;
public class SpireProjectileProbe {
    record Color(int rgb) { static Color fromRGB(int rgb){return new Color(rgb);} }
    enum Particle { END_ROD, CRIT, SMOKE, EXPLOSION_EMITTER, LARGE_SMOKE, DUST;
        record DustOptions(Color color,float size){}
    }
    enum Sound {
        BLOCK_BEACON_POWER_SELECT, BLOCK_AMETHYST_BLOCK_BREAK, BLOCK_BONE_BLOCK_BREAK,
        ENTITY_ENDER_DRAGON_SHOOT, ENTITY_SKELETON_SHOOT, ENTITY_ARROW_SHOOT,
        ENTITY_ARROW_HIT, ENTITY_GENERIC_EXPLODE
    }
    enum FluidCollisionMode { NEVER }
    static class Vector {
        double x,y,z;
        Vector(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
        double lengthSquared(){return x*x+y*y+z*z;}
        double length(){return Math.sqrt(lengthSquared());}
        Vector setY(double value){y=value;return this;}
        Vector multiply(double factor){x*=factor;y*=factor;z*=factor;return this;}
        Vector normalize(){return multiply(1/length());}
        Vector subtract(Vector other){x-=other.x;y-=other.y;z-=other.z;return this;}
    }
    static class World {
        final List<Particle.DustOptions> dust = new ArrayList<>();
        void spawnParticle(Particle particle,Location at,int count,double x,double y,double z,double speed,
                           Particle.DustOptions ink){dust.add(ink);}
        boolean cover;
        void playSound(Location at,Sound sound,float volume,float pitch){}
        void spawnParticle(Particle particle,Location at,int count,double x,double y,double z,double speed){}
        Object rayTraceBlocks(Location at,Vector vector,double length,FluidCollisionMode mode,boolean ignore){
            return cover?new Object():null;
        }
    }
    static class Block {
        boolean isPassable(){return true;}
        boolean isLiquid(){return false;}
    }
    static class Location {
        final World world; double x,y,z;
        Location(World world,double x,double y,double z){this.world=world;this.x=x;this.y=y;this.z=z;}
        public Location clone(){return new Location(world,x,y,z);}
        Location add(Vector delta){return add(delta.x,delta.y,delta.z);}
        Location add(double dx,double dy,double dz){x+=dx;y+=dy;z+=dz;return this;}
        void setY(double value){y=value;}
        double getX(){return x;} double getY(){return y;} double getZ(){return z;}
        World getWorld(){return world;}
        Block getBlock(){return new Block();}
        Vector toVector(){return new Vector(x,y,z);}
    }
    static class Player {
        final UUID id=UUID.randomUUID(); Location at;
        Player(Location at){this.at=at;}
        UUID getUniqueId(){return id;} World getWorld(){return at.world;}
        Location getLocation(){return at.clone();}
        boolean isOnline(){return true;} boolean isDead(){return false;}
    }
    static class Skeleton {
        Location at;
        Skeleton(Location at){this.at=at;}
        World getWorld(){return at.world;} Location getLocation(){return at.clone();}
        Location getEyeLocation(){return at.clone().add(0,2.4,0);}
        double getX(){return at.x;} double getZ(){return at.z;}
    }
    static class Arrow {
        final UUID id=UUID.randomUUID(); Location at; ArrowKind kind; Vector direction;
        boolean live=true; double damage; Skeleton shooter;
        int getEntityId(){return id.hashCode();}
        boolean isInBlock(){return false;}
        Vector getVelocity(){return new Vector(direction.x,direction.y,direction.z);}
        Arrow(Location at,Vector direction){this.at=at;this.direction=direction;}
        boolean isValid(){return live;} boolean isDead(){return !live;}
        void setShooter(Skeleton skeleton){shooter=skeleton;}
        void setDamage(double amount){damage=amount;}
        Location getLocation(){return at.clone();} UUID getUniqueId(){return id;}
    }
    record ProjectileHitEvent(Object getEntity,Object getHitEntity,Block getHitBlock){}
    record SpireCast(Ability ability,UUID target,Location locked,int releaseTick){}
    static class HailVolley {
        final Location centre; final double[][] offsets; final int releaseTick,volley;
        final Set<UUID> hits=new HashSet<>(); final List<Arrow> arrows=new ArrayList<>();
        boolean released;
        HailVolley(Location centre,double[][] offsets,int t,int i){this.centre=centre;this.offsets=offsets;releaseTick=t;volley=i;}
    }
    record HailDrop(int expires,HailVolley volley,Arrow arrow){}
    static class RuptureBolt {
        final Arrow arrow; final int born; final Set<UUID> hits=new HashSet<>();
        RuptureBolt(Arrow arrow,int born){this.arrow=arrow;this.born=born;}
    }
    final World world=new World();
    final Skeleton pillarSkeleton=new Skeleton(new Location(world,0,85,0));
    final Player victim=new Player(new Location(world,10,69,0));
    final List<HailVolley> hailVolleys=new ArrayList<>();
    final List<HailDrop> hailDrops=new ArrayList<>();
    final List<RuptureBolt> ruptureBolts=new ArrayList<>();
    final List<Arrow> spireTripleArrows=new ArrayList<>();
    final SpireProjectileProbe riftRam=this;
    final Host host=new Host();
    boolean spireHailHeld,closed;
    int skeletonLastBone,skeletonLastHail,skeletonLastRupture,skeletonLastTriple,skeletonNextCastTick,tick;
    Movement skeletonMovement=Movement.PLATFORM;
    SpireCast skeletonCast;
    class Host {
        final List<Arrow> arrows=new ArrayList<>();
        final List<String> poses=new ArrayList<>();
        int attempts,accepted,leases,closedLeases;
        boolean beginHail(int count){
            check(count==6 && leases==closedLeases,"reserve a full solo fan once");
            leases++;
            return true;
        }
        void endHail(){ closedLeases++; }
        boolean damageAllowed=true, owns=true;
        boolean active(){return true;} boolean owns(Object entity){return owns;}
        void pose(Skeleton skeleton,String pose,int ticks){poses.add(pose);}
        void log(String message){}
        List<Player> players(){return List.of(victim);}
        int floorY(){return 68;} int scalePlayers(){return 4;}
        boolean inArena(Location at){return at.world==world&&Math.abs(at.x)<30&&Math.abs(at.z)<30;}
        boolean canLaunchBoneArrow(Location at){return at.y<=90;}
        Arrow spawnBoneArrow(Location at,Vector direction,double speed,double damage){
            Arrow arrow=new Arrow(at.clone(),direction);arrows.add(arrow);return arrow;
        }
        boolean prepareBoneArrow(Arrow arrow,ArrowKind kind){arrow.kind=kind;return true;}
        void remove(Arrow arrow){arrow.live=false;}
        boolean damage(Skeleton skeleton,Player player,double amount){
            attempts++;
            if(!damageAllowed)return false;
            accepted++;
            return true;
        }
    }
    static final String ARROW_SPELL_EXPLOSIVE="old";
    final Object keyArrowSpell=new Object();
    boolean isEventArrow(Arrow arrow){return arrow.live&&arrow.kind!=null;}
    boolean skeletonAlive(){return true;}
    void presentSpireCharge(List<Player> players,SpireCast cast){}
    boolean fireBoneRain(Location at){throw new AssertionError("retired mode");}
    boolean stoneAirClear(Location at){return host.inArena(at);}
    void deferEventArrowHitCleanup(Arrow arrow){}
    String readString(Arrow arrow,Object key){return null;}
    void detonateExplosiveArrow(Arrow arrow,Location at){throw new AssertionError("legacy AoE");}
    void markRitualProjectileTerminal(Arrow arrow,String type,Object target,String reason){}
    void cleanupEventArrow(UUID id){}
    {METHODS}
    static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    void commit(Ability ability,int due){skeletonCast=new SpireCast(ability,victim.id,victim.getLocation(),due);}
    void releaseAt(int at){tick=at;tickSpireCast(host.players());}
    void physicalHit(Arrow arrow){
        arrow.at=victim.getLocation().add(0,.9,0);
        onEventArrowHit(new ProjectileHitEvent(arrow,null,new Block()));
    }
    public static void main(String[] args){
        var test=new SpireProjectileProbe();
        test.commit(Ability.TRIPLE_SHOT,14);
        test.releaseAt(14);
        check(test.spireTripleArrows.size()==3,"all triple arrows launched");
        check(test.spireTripleArrows.stream().allMatch(a->a.kind==ArrowKind.TRIPLE
                && a.damage>0 && a.shooter==test.pillarSkeleton),"explicit owned direct projectiles");
        test.tickSkeletonProjectiles();
        var trail = test.spireTripleArrows.get(0).at.world.dust;
        check(trail.size()==9 && trail.stream().allMatch(d->d.color().rgb()==0xFFDA72)
                && trail.get(0).size()>trail.get(2).size(), "three tapered gold trails");
        test.commit(Ability.SKY_HAIL,100);
        test.releaseAt(84);
        check(test.host.poses.contains("WAVE_HAIL_CHARGE")&&test.hailVolleys.isEmpty(),"late sample opens full hold");
        test.releaseAt(105);
        check(test.hailVolleys.isEmpty(),"hail fired before held aim completed");
        test.releaseAt(106);
        check(test.hailVolleys.size()==3,"three physical volley reservations");
        for(int i=0;i<3;i++){
            test.tick=106+i*16;
            test.tickSkeletonProjectiles();
            check(test.hailDrops.size()==6*(i+1),"six actual arrows per separated volley");
        }
        check(test.hailDrops.stream().allMatch(d->d.arrow().kind==ArrowKind.RAIN&&d.arrow().direction.y<0),
                "hail arrows fall instead of using the triple fan");
        check(test.host.leases==3 && test.host.closedLeases==3,"each fan returns unused slots");
        var first=test.hailDrops.get(0);
        var second=test.hailDrops.get(1);
        test.host.damageAllowed=false;
        test.physicalHit(first.arrow());
        check(test.host.attempts==1&&test.host.accepted==0,"cancelled hail hit does not consume player receipt");
        test.host.damageAllowed=true;
        test.physicalHit(second.arrow());
        test.physicalHit(test.hailDrops.get(0).arrow());
        check(test.host.attempts==2&&test.host.accepted==1,"one accepted hit per player per volley");
        test.commit(Ability.RUPTURE_ARROW,180);
        test.releaseAt(180);
        var heavy=test.ruptureBolts.get(0).arrow;
        check(heavy.kind==ArrowKind.RUPTURE&&heavy.damage==0,"explicit heavy projectile uses collision AoE only");
        test.physicalHit(heavy);test.physicalHit(heavy);
        check(test.host.accepted==2&&!heavy.live,"heavy AoE consumes actual collision once");
        test.commit(Ability.RUPTURE_ARROW,220);
        test.releaseAt(220);
        test.tick=300;
        test.tickSkeletonProjectiles();
        check(test.host.accepted==2&&test.ruptureBolts.isEmpty(),"expiry never manufactures impact");
        test.skeletonMovement=Movement.FALLING;
        test.cancelSkeletonProjectiles();
        check(test.host.arrows.stream().noneMatch(a->a.live),"fall cleanup removes every owned projectile");
    }
}
'''

"""Execute the real projectile adapters of the Wave 6 marksman.

The shipped "bone rain" was a second horizontal fan, i.e. the triple shot with a
different spread. This probe runs the production ``fireBoneRain`` and proves the
arrows are spawned BONE_RAIN_HEIGHT above the target's feet, are pushed straight
down, and are handed to the host's arrow path as explicit RAIN arrows with
gravity ON -- while the triple shot stays a straight, gravity-off fan.

It also runs the §6.7 rupture bolt, which must be one independently aimed heavy
projectile tagged as RUPTURE (never inferred from a damage threshold).
"""
from pathlib import Path
import subprocess

from tests.test_wave_navigation_adapter import extract

ROOT = Path(__file__).resolve().parents[1]
DOMAIN = ROOT / "copimine-end-event/src/me/copimine/endevent/domain"
RUNTIME = ROOT / "copimine-end-event/src/me/copimine/endevent/runtime/RiftRamEncounter.java"

PROBE = r'''
import java.util.*;
import me.copimine.endevent.domain.WaveSixPillarSkeletonPolicy;
import me.copimine.endevent.domain.WaveSixPillarSkeletonPolicy.ArrowKind;
public class RamBoneRainProbe {
    enum Sound { ENTITY_SKELETON_SHOOT }
    enum FluidCollisionMode { NEVER }
    static class World {
        int sounds;
        Object rayTraceBlocks(Location at,Vector direction,double range,FluidCollisionMode mode,boolean ignore){return null;}
        void playSound(Location l,Sound s,float a,float b){sounds++;}
        public boolean equals(Object o){return o instanceof World;}
        public int hashCode(){return 1;}
    }
    static class Vector {
        double x,y,z;
        Vector(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
        double getY(){return y;} Vector normalize(){return this;}
        Vector setY(double v){y=v;return this;}
        double lengthSquared(){return x*x+y*y+z*z;}
        double length(){return Math.sqrt(lengthSquared());}
        Vector multiply(double factor){return new Vector(x*factor,y*factor,z*factor);}
        Vector subtract(Vector o){x-=o.x;y-=o.y;z-=o.z;return this;}
    }
    static class Location {
        World world;double x,y,z;
        Location(World w,double x,double y,double z){world=w;this.x=x;this.y=y;this.z=z;}
        public Location clone(){return new Location(world,x,y,z);}
        Location add(double dx,double dy,double dz){x+=dx;y+=dy;z+=dz;return this;}
        Vector toVector(){return new Vector(x,y,z);}
        World getWorld(){return world;}
        double getX(){return x;}double getY(){return y;}double getZ(){return z;}
    }
    static class Arrow {
        final World world;final double x,y,z;final double dirX,dirY,dirZ;
        Object shooter;boolean gravitySet,gravity;double damage,customDamage;
        Arrow(Location o,Vector d){world=o.world;x=o.x;y=o.y;z=o.z;dirX=d.x;dirY=d.y;dirZ=d.z;}
        void setShooter(Object s){shooter=s;}void setDamage(double d){customDamage=d;}
    }
    static class Skeleton {World world=new World();
        Location getLocation(){return new Location(world,0,69,0);}
        Location getEyeLocation(){return new Location(world,0,70.6,0);}
        double getX(){return 0;}double getY(){return 69;}double getZ(){return 0;}
        World getWorld(){return world;}}
    static class Player {
        final World world;double x,y,z;
        Player(World w,double x,double y,double z){world=w;this.x=x;this.y=y;this.z=z;}
        World getWorld(){return world;}
        double getX(){return x;}double getY(){return y;}double getZ(){return z;}
        Location getLocation(){return new Location(world,x,y,z);}
        Location getEyeLocation(){return new Location(world,x,y+1.6,z);}
    }
    static final class RuptureBolt {
        final Arrow arrow;final int born;final Set<UUID> hits=new HashSet<>();
        RuptureBolt(Arrow a,int b){arrow=a;born=b;}
    }
    Skeleton pillarSkeleton=new Skeleton();
    int removed,prepared,preparedRain,preparedTriple,preparedRupture;
    final List<Arrow> arrows=new ArrayList<>();
    final List<Arrow> spireTripleArrows=new ArrayList<>();
    final List<RuptureBolt> ruptureBolts=new ArrayList<>();
    int tick;
    boolean prepareResult=true;
    int rejectAt=-1;
    class Host {
        Arrow spawnBoneArrow(Location o,Vector d,double speed,double damage){
            Arrow a=new Arrow(o,d);arrows.add(a);return a;
        }
        boolean prepareBoneArrow(Arrow a,ArrowKind kind){prepared++;
            if(kind==ArrowKind.RAIN)preparedRain++;
            if(kind==ArrowKind.TRIPLE)preparedTriple++;
            if(kind==ArrowKind.RUPTURE)preparedRupture++;
            a.gravitySet=true;a.gravity=kind!=ArrowKind.TRIPLE;
            return prepareResult&&prepared!=rejectAt;}
        boolean canLaunchBoneArrow(Location origin){return true;}
        void remove(Arrow a){removed++;}
        void log(String message){}
    }
    Host host=new Host();
''' + "\n" + "{METHODS}" + r'''
    static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
    public static void main(String[] args){
        var p=new RamBoneRainProbe();
        World world=p.pillarSkeleton.world;
        Player target=new Player(world,10,69,0);
        check(p.fireBoneRain(target.getLocation()), "valid rain refused");
        int expected=WaveSixPillarSkeletonPolicy.BONE_RAIN_ARROWS;
        check(p.arrows.size()==expected,"rain volley size, was "+p.arrows.size());
        check(p.prepared==expected&&p.preparedRain==expected,"every rain arrow must be handed over as RAIN");
        for(var a:p.arrows){
            check(Math.abs(a.y-(69+WaveSixPillarSkeletonPolicy.BONE_RAIN_HEIGHT))<1e-6,
                    "rain arrow must spawn above the target, was y="+a.y);
            check(a.dirX==0&&a.dirY==-1&&a.dirZ==0,"rain arrow must be pushed straight down, dir="+a.dirX+","+a.dirY+","+a.dirZ);
            check(a.gravity&&a.gravitySet,"rain arrow must have gravity enabled");
            check(a.shooter==p.pillarSkeleton,"rain arrow must be attributed to the marksman");
            check(Math.abs(a.customDamage-WaveSixPillarSkeletonPolicy.ARROW_DAMAGE)<1e-9,"rain arrow damage");
        }
        // Horizontal pattern is centred on the victim and spreads.
        boolean offCentre=false;double maxR=0;
        for(var a:p.arrows){
            double r=Math.hypot(a.x-10,a.z-0);
            maxR=Math.max(maxR,r);
            if(r>1e-9)offCentre=true;
            check(r<=WaveSixPillarSkeletonPolicy.BONE_RAIN_SPREAD+1e-6,"rain arrow outside spread, r="+r);
        }
        check(offCentre,"rain volley must bracket the target, not stack on it");
        check(maxR>0.5,"rain volley must visibly spread");
        // A refused hand-off must not leave the arrow in the world.
        p.arrows.clear();p.removed=0;p.prepared=0;p.preparedRain=0;p.prepareResult=false;
        check(!p.fireBoneRain(target.getLocation()), "completely refused rain claimed success");
        check(p.removed==1,"refused hand-off leaked arrows");
        p.arrows.clear();p.removed=0;p.prepared=0;p.preparedRain=0;p.prepareResult=true;p.rejectAt=2;
        check(!p.fireBoneRain(target.getLocation()), "partial rain claimed success");
        check(p.removed==2, "partial rain failed to roll back both arrows");
        // The triple shot stays a straight, gravity-off fan, tagged as TRIPLE.
        p.arrows.clear();p.prepared=0;p.preparedRain=0;p.preparedTriple=0;p.prepareResult=true;
        p.removed=0;p.rejectAt=-1;
        check(p.fireBoneVolley(target.getLocation(), WaveSixPillarSkeletonPolicy.tripleShotDirections(1.0D,0.0D),
                WaveSixPillarSkeletonPolicy.TRIPLE_SHOT_SPEED, WaveSixPillarSkeletonPolicy.ARROW_DAMAGE), "triple refused");
        check(p.prepared==WaveSixPillarSkeletonPolicy.TRIPLE_SHOT_ARROWS,"triple volley size");
        check(p.preparedTriple==WaveSixPillarSkeletonPolicy.TRIPLE_SHOT_ARROWS,"the fan must be tagged TRIPLE");
        check(p.preparedRain==0,"the triple shot must never be marked as rain");
        for(var a:p.arrows) check(!a.gravity,"the triple shot must keep gravity off");
        // §6.7: the rupture bolt is one independently aimed heavy projectile.
        p.arrows.clear();p.removed=0;p.prepared=0;p.preparedTriple=0;
        p.preparedRain=0;p.preparedRupture=0;p.prepareResult=true;p.rejectAt=-1;
        check(p.fireRuptureBolt(target.getLocation()), "rupture bolt refused");
        check(p.arrows.size()==1,"the rupture bolt must be one projectile, was "+p.arrows.size());
        check(p.preparedRupture==1,"the bolt must be handed over as RUPTURE");
        check(p.preparedTriple==0&&p.preparedRain==0,"the bolt must not be confused with another arrow");
        var bolt=p.arrows.getFirst();
        check(Math.abs(bolt.customDamage)<1e-9,"the bolt's hit is resolved by its own AoE, not arrow damage");
        check(bolt.gravity&&bolt.gravitySet,"the bolt must obey gravity on its arc");
        check(bolt.dirX>0.0D,"the bolt must be aimed at the target, dirX="+bolt.dirX);
        check(bolt.shooter==p.pillarSkeleton,"the bolt must be attributed to the marksman");
        check(p.ruptureBolts.size()==1,"the bolt must enter the in-flight list");
        // A refused bolt must not leak a projectile.
        p.arrows.clear();p.ruptureBolts.clear();p.removed=0;p.prepared=0;p.preparedRupture=0;
        p.prepareResult=false;
        check(!p.fireRuptureBolt(target.getLocation()), "a refused bolt claimed success");
        check(p.removed==1,"a refused bolt leaked its projectile");
        check(p.ruptureBolts.isEmpty(),"a refused bolt must not enter the in-flight list");
    }
}
'''


def build_probe(tmp_path):
    source = RUNTIME.read_text("utf-8")
    methods = "\n".join(extract(source, signature) for signature in (
        "boolean fireBoneRain(Location target)",
        "boolean spireShotClear(Location origin, Location at)",
        "boolean fireBoneVolley(Location target, double[][] directions, double speed, double damage)",
        "boolean releaseSpireArrow(List<Arrow> volley,",
        "boolean fireRuptureBolt(Location target)",
    ))
    probe = tmp_path / "RamBoneRainProbe.java"
    probe.write_text(PROBE.replace("{METHODS}", methods), encoding="utf-8")
    built = subprocess.run(
        ["javac", "-encoding", "UTF-8", "-d", str(tmp_path),
         str(DOMAIN / "WaveSixPillarSkeletonPolicy.java"), str(DOMAIN / "RiftRamPolicy.java"), str(probe)],
        capture_output=True, text=True,
    )
    assert built.returncode == 0, built.stdout + built.stderr
    return tmp_path


def run_probe(tmp_path):
    ran = subprocess.run(["java", "-cp", str(tmp_path), "RamBoneRainProbe"],
                         capture_output=True, text=True)
    assert ran.returncode == 0, ran.stdout + ran.stderr


def test_the_rain_volley_really_falls_and_the_triple_shot_stays_straight(tmp_path):
    run_probe(build_probe(tmp_path))


def test_the_rupture_bolt_is_one_aimed_heavy_projectile_with_its_own_aoe():
    """The bolt's blast is one counted hit in a real radius, never a damage rule."""
    source = RUNTIME.read_text("utf-8")
    body = extract(source, "void detonateRupture(Location at, List<Player> players, RuptureBolt bolt)")
    assert "Particle.EXPLOSION_EMITTER" in body, "the bolt must detonate with a real explosion"
    assert "RUPTURE_RADIUS" in body and "RUPTURE_DAMAGE" in body
    assert "bolt.hits.add(player.getUniqueId())" in body, "one counted hit per body"
    assert "spireImpactCanHit(at, player, WaveSixPillarSkeletonPolicy.RUPTURE_RADIUS)" in body
    contact = extract(source, "boolean spireImpactCanHit(Location at, Player player, double radius)")
    assert "distance <= radius" in contact and "rayTraceBlocks" in contact
    policy = (DOMAIN / "WaveSixPillarSkeletonPolicy.java").read_text("utf-8")
    assert "RUPTURE_RADIUS = 4.0D" in policy
    assert "RUPTURE_CHARGE_TICKS = 34" in policy
    # Explicit kinds, not a damage threshold.
    assert "ArrowKind" in source
    server = (ROOT / "copimine-end-event/src/me/copimine/endevent/CopiMineEndEvent.java").read_text("utf-8")
    assert "public boolean prepareBoneArrow(Arrow arrow," in server
    assert "WaveSixPillarSkeletonPolicy.ArrowKind kind" in server
    assert "case RUPTURE ->" in server
    assert "SPIRE_LANCE_DAMAGE" not in server.split("prepareBoneArrow")[1][:600]

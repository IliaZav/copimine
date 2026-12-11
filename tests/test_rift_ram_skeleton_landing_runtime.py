"""Execute the real final-pillar drop: gravity, ground contact, durable commit.

The shipped drop teleported the actor to the floor and declared itself landed in
the same call, so there was no fall to see and a checkpoint could record a
landing before any physics ran. These probes run the production
``dropPillarSkeleton`` / ``tickSkeletonFall`` / ``landPillarSkeleton`` against a
deterministic body and prove the landing is only committed after the actor's own
ground contact, with a bounded fallback when physics cannot settle.
"""
from pathlib import Path
import subprocess
import pytest
from tests.test_wave_navigation_adapter import extract

ROOT = Path(__file__).resolve().parents[1]
DOMAIN = ROOT / "copimine-end-event/src/me/copimine/endevent/domain"
RUNTIME = ROOT / "copimine-end-event/src/me/copimine/endevent/runtime/RiftRamEncounter.java"

PROBE = r'''
import me.copimine.endevent.domain.WaveSixPillarSkeletonPolicy;
import me.copimine.endevent.domain.WaveSixPillarSkeletonPolicy.Movement;
import me.copimine.endevent.domain.RiftRamPolicy;
import java.util.UUID;
public class RamLandingProbe {
    enum Sound { ENTITY_SKELETON_STEP }
    enum Material {
        AIR, STONE, FIRE, SOUL_FIRE, MAGMA_BLOCK, LAVA;
        boolean isOccluding(){return this==STONE||this==MAGMA_BLOCK;}
    }
    record Block(Material type) {
        boolean isPassable(){return !type.isOccluding();}
        boolean isLiquid(){return type==Material.LAVA;}
        Material getType(){return type;}
    }
    static class World {
        int sounds; boolean trench, noExit;
        void playSound(Location l,Sound s,float a,float b){sounds++;}
        int getMinHeight(){return -64;} int getMaxHeight(){return 320;}
        boolean isChunkLoaded(int x,int z){return true;}
        Block cell(Location at) {
            if (at.getBlockY()!=68) return new Block(Material.AIR);
            if ((trench && Math.abs(at.x)<2.5)
                    || (noExit && (Math.abs(at.x)>.49 || Math.abs(at.z)>.49)))
                return new Block(Material.LAVA);
            return new Block(Material.STONE);
        }
    }
    static class Vector {
        final double x,y,z;
        Vector(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
        Vector(){this(0,0,0);}
        double getX(){return x;} double getY(){return y;} double getZ(){return z;}
    }
    static class Location {
        double x,y,z;World world;
        Location(World w,double x,double y,double z){world=w;this.x=x;this.y=y;this.z=z;}
        Location(World w,double x,double y,double z,float yaw,float pitch){this(w,x,y,z);}
        public Location clone(){return new Location(world,x,y,z);}
        Location add(double dx,double dy,double dz){x+=dx;y+=dy;z+=dz;return this;}
        int getBlockX(){return (int)Math.floor(x);}
        int getBlockY(){return (int)Math.floor(y);}
        int getBlockZ(){return (int)Math.floor(z);}
        float getYaw(){return 0;} float getPitch(){return 0;}
        Block getBlock(){return world.cell(this);}
        double distanceSquared(Location at){
            return (x-at.x)*(x-at.x)+(y-at.y)*(y-at.y)+(z-at.z)*(z-at.z);
        }
        void setY(double value){y=value;}
        World getWorld(){return world;}
        double getX(){return x;} double getY(){return y;} double getZ(){return z;}
    }
    static class Entity {
        final UUID id=UUID.randomUUID();
        UUID getUniqueId(){return id;}
    }
    static class Skeleton extends Entity {
        final World world=new World();
        Location at;
        boolean grounded,dead,ai=true,aware=true;
        Skeleton(double y){at=new Location(world,0,y,0);}
        Location getLocation(){return at;}
        World getWorld(){return world;}
        boolean isOnGround(){return grounded;}
        Vector getVelocity(){return new Vector(0,0,0);}
        void setVelocity(Vector v){}
        void setGravity(boolean value){}
        void setAI(boolean value){ai=value;}
        void setAware(boolean value){aware=value;}
        void setTarget(Object target){}
        void setFallDistance(float distance){}
    }
    class Host {
        int saves;
        boolean acceptMove=true, rewriteMove;
        boolean active=true;
        boolean active(){return active;}
        int floorY(){return 68;}
        boolean inArena(Location l){return l.y>=65&&l.y<=71;}
        boolean move(Skeleton e,Location at){
            if(!acceptMove)return false;
            e.at=at.clone();
            if (rewriteMove) e.at.y+=.4;
            return true;
        }
        boolean checkpoint(){saves++;return !saveFailure;}
        boolean saveFailure;
        // Pose cues are client-facing only; the landing contract is physics.
        void pose(Skeleton e,String pose,int durationTicks){}
    }
    Skeleton pillarSkeleton=new Skeleton(69+RiftRamPolicy.pillarPlatformHeight(6));
    UUID pillarSkeletonId=pillarSkeleton.id;
    Location pillar=new Location(pillarSkeleton.world,0,69,0);
    Host host=new Host();
    boolean closed;
    Movement skeletonMovement=Movement.PLATFORM;
    Location skeletonMoveDestination;
    Object skeletonCast;
    int impacts=7,tick,skeletonFallStart,cues;
    String failure;
    boolean skeletonAlive(){return !pillarSkeleton.dead;}
    void fail(String reason){failure=reason;closed=true;}
    void cancelSkeletonProjectiles(){}
    void configureSkeletonMovement(){
        pillarSkeleton.ai=skeletonMovement!=Movement.PLATFORM;
        pillarSkeleton.aware=skeletonMovement==Movement.GROUNDED;
    }
    void dust(Location at,int count,double spread,double height){cues++;}
''' + "\n" + "{METHODS}" + r'''
    static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
    public static void main(String[] args){
        String mode=args[0];
        var p=new RamLandingProbe();
        p.tick=10;
        if(mode.equals("teleport-ownership")){
            p.impacts=6;
            Location platform=p.pillarSkeleton.getLocation().clone();
            Location floor=platform.clone();floor.setY(69);
            p.skeletonMoveDestination=platform;
            check(p.spireMovement(p.pillarSkeleton)==Movement.PLATFORM,
                    "standing owner failed admission");
            check(p.spireMovement(new Skeleton(69))==null&&p.spireMovement(null)==null,
                    "another UUID inherited spire movement");
            check(p.permitsSpireTeleport(p.pillarSkeleton,platform)
                    &&!p.permitsSpireTeleport(p.pillarSkeleton,floor),"platform admitted a generic ground correction");
            p.impacts=7;p.dropPillarSkeleton();
            check(!p.permitsSpireTeleport(p.pillarSkeleton,platform),"falling owner could move back to the deck");
            p.skeletonMoveDestination=floor;
            check(p.permitsSpireTeleport(p.pillarSkeleton,floor),"scoped dry fallback was refused");
            p.pillarSkeleton.world.trench=true;
            check(!p.permitsSpireTeleport(p.pillarSkeleton,floor),"scoped permit bypassed blocked terrain");
            p.host.active=false;
            check(p.spireMovement(p.pillarSkeleton)==null,
                    "stale encounter retained spire ownership");
            return;
        }
        p.dropPillarSkeleton();
        // The drop is a release, not a completed landing: no checkpoint and no
        // "fallen" flag may be published before any physics runs.
        check(p.skeletonMovement==Movement.FALLING,"drop did not start a real fall");
        check(p.host.saves==0,"drop committed a checkpoint before physics");
        check(p.pillarSkeleton.ai&&!p.pillarSkeleton.aware,"fall lacks physics or enabled native goals");
        switch(mode){
            case "airborne": {
                p.tick=11;p.pillarSkeleton.at.y=76.6;p.pillarSkeleton.grounded=false;
                p.tickSkeletonFall();
                check(p.skeletonMovement==Movement.FALLING&&p.host.saves==0,"airborne body was declared landed");
                check(!p.closed,"airborne fall failed closed prematurely");
                break;
            }
            case "grounded": {
                p.tick=20;p.pillarSkeleton.at.y=69.0;p.pillarSkeleton.grounded=true;
                p.tickSkeletonFall();
                check(p.skeletonMovement==Movement.GROUNDED,"grounded body did not land");
                check(p.host.saves==1,"grounded landing was not durably committed");
                check(p.cues==2,"landing cues were not published");
                break;
            }
            case "timeout-refused": {
                p.tick=10+WaveSixPillarSkeletonPolicy.FALL_TIMEOUT_TICKS;
                p.pillarSkeleton.at.y=70.5;p.pillarSkeleton.grounded=false;
                p.host.acceptMove=false;
                p.tickSkeletonFall();
                check(p.closed&&"skeleton-landing-refused".equals(p.failure),"unsettled fall did not fail closed");
                check(p.skeletonMovement==Movement.FALLING,"failed fall published landed");
                break;
            }
            case "timeout-redirected": {
                p.tick=10+WaveSixPillarSkeletonPolicy.FALL_TIMEOUT_TICKS;
                p.host.rewriteMove=true;
                p.tickSkeletonFall();
                check(p.closed&&p.host.saves==0,"a true teleport result bypassed actual-position checks");
                break;
            }
            case "no-exit": {
                p.tick=10+WaveSixPillarSkeletonPolicy.FALL_TIMEOUT_TICKS;
                p.pillarSkeleton.at.y=69;
                p.pillarSkeleton.grounded=true;
                p.pillarSkeleton.world.noExit=true;
                p.tickSkeletonFall();
                check(p.closed&&p.host.saves==0,"a stranded dry ledge counted as an escape");
                break;
            }
            case "timeout-accepted": {
                p.tick=10+WaveSixPillarSkeletonPolicy.FALL_TIMEOUT_TICKS;
                p.pillarSkeleton.at.y=70.5;p.pillarSkeleton.grounded=false;
                p.pillarSkeleton.world.trench=true;
                p.tickSkeletonFall();
                check(p.skeletonMovement==Movement.GROUNDED&&!p.closed,"bounded fallback did not settle on the floor");
                check(p.host.saves==1,"bounded fallback was not committed");
                check(p.pillarSkeleton.at.y==69.0,"fallback did not use the arena floor");
                check(Math.abs(p.pillarSkeleton.at.x)>=2.5,"fallback reused the trench column");
                break;
            }
            case "save-failure": {
                p.tick=20;p.pillarSkeleton.at.y=69.0;p.pillarSkeleton.grounded=true;
                p.host.saveFailure=true;
                p.tickSkeletonFall();
                check(p.closed&&"skeleton-landing-checkpoint-failed".equals(p.failure),"checkpoint failure was swallowed");
                break;
            }
            case "dead": {
                p.tick=20;p.pillarSkeleton.dead=true;p.pillarSkeleton.grounded=true;
                p.tickSkeletonFall();
                check(p.skeletonMovement==Movement.FALLING&&p.host.saves==0,"a dead marksman was landed");
                check(!p.closed,"a dead marksman failed the wave");
                break;
            }
            case "drop-once": {
                p.tick=20;p.pillarSkeleton.at.y=69.0;p.pillarSkeleton.grounded=true;
                p.tickSkeletonFall();
                p.dropPillarSkeleton();
                check(p.skeletonMovement==Movement.GROUNDED,"falling restarted after a landing");
                check(p.host.saves==1,"landing replayed");
                break;
            }
            default: throw new AssertionError("unknown mode "+mode);
        }
    }
}
'''


@pytest.fixture(scope="module")
def landing_probe(tmp_path_factory):
    folder = tmp_path_factory.mktemp("ram-landing")
    source = RUNTIME.read_text("utf-8").replace("    public ", "    private ")
    methods = "\n".join(extract(source, signature) for signature in (
        "void dropPillarSkeleton()", "void tickSkeletonFall()", "void landPillarSkeleton(Location at)",
        "boolean moveSkeleton(Location destination)", "static boolean sameSkeletonPosition(Location at, Location to, double tolerance)",
        "boolean skeletonBodyClear(Location at)", "static boolean drySkeletonCell(Location at)",
        "boolean drySkeletonFloor(Location at)", "boolean drySkeletonLanding(Location at)",
        "Location findDrySkeletonLanding(Location origin)",
        "Movement spireMovement(Entity actor)", "boolean isSpireHarbinger(UUID actor)",
        "boolean permitsSpireTeleport(Entity actor, Location destination)",
        "boolean onSkeletonPlatform(Location at)",
    ))
    java = folder / "RamLandingProbe.java"
    java.write_text(PROBE.replace("{METHODS}", methods), encoding="utf-8")
    built = subprocess.run(
        ["javac", "-encoding", "UTF-8", "-d", str(folder),
         str(DOMAIN / "WaveSixPillarSkeletonPolicy.java"),
         str(DOMAIN / "RiftRamPolicy.java"), str(java)],
        capture_output=True, text=True,
    )
    assert built.returncode == 0, built.stdout + built.stderr
    return folder


@pytest.mark.parametrize("mode", ["airborne", "grounded", "timeout-refused",
                                  "timeout-accepted", "timeout-redirected", "save-failure", "dead",
                                  "drop-once", "no-exit", "teleport-ownership"])
def test_landing_is_real_physics_and_durably_committed(landing_probe, mode):
    ran = subprocess.run(["java", "-cp", str(landing_probe), "RamLandingProbe", mode],
                         capture_output=True, text=True)
    assert ran.returncode == 0, ran.stdout + ran.stderr

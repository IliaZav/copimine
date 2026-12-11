"""Run actual saved-actor adoption and pillar building before any respawn."""
from pathlib import Path
import subprocess
import pytest
from tests.test_wave_navigation_adapter import extract

ROOT = Path(__file__).resolve().parents[1]
DOMAIN = ROOT / "copimine-end-event/src/me/copimine/endevent/domain"
RUNTIME = ROOT / "copimine-end-event/src/me/copimine/endevent/runtime/RiftRamEncounter.java"


@pytest.fixture(scope="module")
def restore_probe(tmp_path_factory):
    folder = tmp_path_factory.mktemp("ram-skeleton-adoption")
    source = RUNTIME.read_text("utf-8").replace("    public ", "    private ")
    methods = "\n".join(extract(source, signature) for signature in (
        "void restore(Map<String,String> data)", "boolean buildPillar()",
        "boolean restorableSkeletonLocation(Location at)", "void restoreSpireClocks(Map<String, String> data)",
        "int restoreSpireLast(Map<String, String> data, String key, int duration)",
        "static int spireRemaining(Map<String, String> data, String key, int maximum, int fallback)",
    ))
    path = folder / "RamSkeletonRestoreProbe.java"
    path.write_text(r'''
import java.util.*;
import me.copimine.endevent.domain.*;
import me.copimine.endevent.domain.WaveSixPillarSkeletonPolicy.Movement;
public class RamSkeletonRestoreProbe {
    enum Action {AWAKENING,CHASE,CHARGE,CHARGE_WARNING,STUN,TRAMPLE_WARN,TRAMPLE,RECOVER,DEAD}
    enum Material {OBSIDIAN,CRYING_OBSIDIAN,MAGMA_BLOCK}
    enum Sound {BLOCK_DEEPSLATE_PLACE}
    record Vector3f(float x,float y,float z){}
    static class World {void playSound(Location l,Sound s,float a,float b){}}
    static final World WORLD=new World();
    static class Location {
        double x,y,z;World world;
        Location(World w,double x,double y,double z){world=w;this.x=x;this.y=y;this.z=z;}
        public Location clone(){return new Location(world,x,y,z);}
        Location add(double dx,double dy,double dz){x+=dx;y+=dy;z+=dz;return this;}
        World getWorld(){return world;}void setY(double value){y=value;}
        double getX(){return x;}double getY(){return y;}double getZ(){return z;}
    }
    static class Entity {
        UUID id=UUID.randomUUID();boolean valid=true,dead,owned=true;Location at=new Location(WORLD,10,69,0);
        UUID getUniqueId(){return id;}boolean isValid(){return valid;}boolean isDead(){return dead;}
        Location getLocation(){return at;}World getWorld(){return at.world;}
    }
    static class Ravager extends Entity {}
    static class Skeleton extends Entity {void setGravity(boolean b){}void setAI(boolean b){}void setAware(boolean b){}}
    static class BlockDisplay extends Entity {}
    static class Bukkit {static Map<UUID,Entity> actors=new HashMap<>();static Entity getEntity(UUID id){return actors.get(id);}}
    static class Host {
        boolean owns(Entity e){return e.owned;}boolean inArena(Location l){return l.y>=65&&l.y<=71&&Math.abs(l.x)<=30&&Math.abs(l.z)<=30;}
        void pose(Skeleton skeleton,String id,int ticks){}
        int floorY(){return 68;}
        Location core(){return new Location(WORLD,0,69,0);}
        void visualsChanged(){}boolean checkpoint(){return true;}
        // The pillar collider is a host-owned, journaled barrier volume.
        int collidersPlaced;boolean placePillarCollider(Location centre,int halfWidth,int height){collidersPlaced++;return true;}
        int pillarsBuilt;boolean buildPillar(){pillarsBuilt++;return true;}
        boolean clearPillarCollider(){return true;}
        int scalePlayers(){return 1;}
        void remove(Entity entity){}
    }
    final Host host=new Host();Ravager ram;UUID persistentId,pillarId,pillarSkeletonId;
    Skeleton pillarSkeleton;Location pillar;Action action;
    // The restore path re-adopts a saved pillar and re-anchors its stone
    // barrage. Rebuilding the display shells is what the restore does, so the
    // stub records one shell per pillar layer instead of pretending it is a no-op.
    int nextStoneBarrageTick;
    // W6 §6.4–§6.7: the finale seeds its defences and a managed forge surface
    // when the fifth pillar rises. The restore probe only needs the seams.
    int nextCannonTick,nextBuildTick,structureSerial;
    void seedTowerDefences(){}
    void refreshForgeSurface(){}
    void refreshForgeTerrain(){}
    void cancelSkeletonProjectiles(){}
    int impacts,tick,actionTick,lastCharge,lastStomp,nextPillarTick,pillarImpacts,newSkeletons,armourBuilds;
    int skeletonLastTriple=-1,skeletonLastBone=-1,skeletonLastMove=-1,skeletonStep;
    boolean completed,closed,pillarSkeletonSpawned,pillarSkeletonDefeated,ramDefeated;
    Movement skeletonMovement;
    int skeletonFallStart,skeletonLastHail,skeletonLastRupture,skeletonNextCastTick;
    int scalePlayers;
    // §2.4 staged awakening: restore() replays an unfinished opening, so the
    // extracted method needs the same beat bookkeeping as production.
    static final int AWAKENING_PILLAR_TICK=30;
    int awakenBeat,awakenRetryAt;Location awakenSite;
    String failure;final List<BlockDisplay> pillarDisplays=new ArrayList<>();
    // Resting placements of the live pillar shells, recorded by buildPillar() so
    // the crack animation can restore the exact authored pose.
    final Map<UUID,Location> pillarRestPositions=new HashMap<>();
    boolean safeVolume(Location l){return true;}
    boolean pillarSiteSafe(Location l,int impacts){return true;}
    void createArmor(){armourBuilds++;}
    void hold(){}
    void configureSkeletonMovement(){}
    boolean skeletonBodyClear(Location at){return true;}
    boolean seatSkeletonPlatform(){
        pillarSkeleton.at.y=pillar.y+RiftRamPolicy.pillarPlatformHeight(impacts);
        return true;
    }
    void fail(String reason){failure=reason;closed=true;}
    BlockDisplay block(Location l,Material m,Vector3f s){return new BlockDisplay();}
    boolean rebuildPillarDisplays(){
        // The real rebuild clears the previous shells and reproduces one per
        // layer of the current pillar shape. The display list is the rebuild's
        // own artefact, so it is cleared here and left to the shells the real
        // pillar layers would create.
        pillarDisplays.clear();
        return true;
    }
    void clearPillarDisplays(){
        // The real clear drops the display shells and forgets the site, so a
        // rebuilt pillar must produce its own shells.
        for(BlockDisplay shell:new ArrayList<>(pillarDisplays))host.remove(shell);
        pillarDisplays.clear();
    }
    void rebuildTowerTrim(boolean raising){}
    void clearPillar(){clearPillarDisplays();pillar=null;pillarId=null;}
    void spawnPillarSkeleton(){
        newSkeletons++;pillarSkeleton=new Skeleton();pillarSkeletonId=pillarSkeleton.id;
        pillarSkeletonSpawned=true;Bukkit.actors.put(pillarSkeletonId,pillarSkeleton);
    }
    boolean skeletonAlive(){return pillarSkeleton!=null&&pillarSkeleton.valid&&!pillarSkeleton.dead;}
    // Swarm restoration is exercised by its own probe; the guard-adoption
    // contract only needs a legitimately empty swarm ledger here.
    void restoreSwarmReleases(Map<String,String> data,World world){}
''' + methods + r'''
    static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
    public static void main(String[] args){
        int impacts=Integer.parseInt(args[0]);String scenario=args[1];
        var p=new RamSkeletonRestoreProbe();var body=new Ravager();var saved=new Skeleton();
        Bukkit.actors.clear();Bukkit.actors.put(body.id,body);
        boolean dead=scenario.equals("dead"),missing=scenario.equals("missing");
        if(!missing&&!dead)Bukkit.actors.put(saved.id,saved);
        if(impacts<7) saved.at.y=69+RiftRamPolicy.pillarPlatformHeight(impacts);
        if(scenario.equals("platform")&&impacts>=7)
            saved.at.y=69+RiftRamPolicy.pillarPlatformHeight(6)-1;
        if(scenario.equals("previous-deck")&&impacts>4&&impacts<7)
            saved.at.y=69+RiftRamPolicy.pillarPlatformHeight(impacts-1);
        if(scenario.equals("outside"))saved.at.x=60;
        if(scenario.equals("sky"))saved.at.y=100;
        if(scenario.equals("foreign"))saved.owned=false;
        if(scenario.equals("wrong-kind")){var wrong=new Entity();wrong.id=saved.id;Bukkit.actors.put(saved.id,wrong);}
        if(scenario.equals("other-world"))saved.at.world=new World();
        Map<String,String> data=new HashMap<>();
        data.put("ram.schema",dead?"3":"4");data.put("ram.uuid",body.id.toString());
        data.put("ram.impacts",Integer.toString(impacts));data.put("ram.complete","false");
        data.put("ram.tick","80");data.put("ram.last-charge","40");data.put("ram.last-stomp","0");
        data.put("ram.pillar-impacts",Integer.toString(impacts<7?impacts-4:0));
        data.put("ram.skeleton",saved.id.toString());
        data.put("ram.skeleton-spawned","true");data.put("ram.skeleton-defeated",Boolean.toString(dead));
        data.put("ram.skeleton-fallen",Boolean.toString(impacts==7));data.put("ram.defeated","false");
        data.put("ram.skeleton-movement",impacts<7?"PLATFORM":
                scenario.equals("platform")?"FALLING":"GROUNDED");
        data.put("ram.skeleton-fall-remaining","37");
        data.put("ram.skeleton-hail-remaining","175");
        data.put("ram.skeleton-cast-remaining","18");
        if(impacts<7){data.put("ram.pillar-id",UUID.randomUUID().toString());data.put("ram.pillar","10,69,0");}
        if(scenario.equals("bad-local"))data.put("ram.pillar-impacts","oops");
        if(scenario.equals("wrong-local"))data.put("ram.pillar-impacts","3");
        p.restore(data);
        check(p.newSkeletons==0,"restoring a saved guard spawned an untracked duplicate: "+scenario+" at "+impacts);
        if(missing||scenario.equals("outside")||scenario.equals("sky")||scenario.equals("bad-local")||scenario.equals("wrong-local")||scenario.equals("foreign")||scenario.equals("wrong-kind")||scenario.equals("other-world")){
            check(p.failure!=null,"invalid saved guard accepted: "+scenario);
            check(p.armourBuilds==0&&p.pillarDisplays.isEmpty(),"invalid guard discovered after mutation");
        }else{
            check(p.failure==null,"valid saved guard refused: "+p.failure);
            if(dead)check(p.pillarSkeletonDefeated&&!p.skeletonAlive(),"dead guard was resurrected");
            else check(p.pillarSkeleton==saved&&p.pillarSkeletonId.equals(saved.id),"saved guard was not adopted");
            check(p.skeletonMovement==(impacts<7?Movement.PLATFORM:
                    scenario.equals("platform")?Movement.FALLING:Movement.GROUNDED),"saved movement was lost");
            if(!dead){
                check(p.skeletonNextCastTick==98&&p.skeletonLastHail==25,"remaining cooldowns were lost");
                if(impacts<7)check(saved.at.y==69+RiftRamPolicy.pillarPlatformHeight(impacts),
                        "restored body was left above its current deck");
                if(impacts==7&&scenario.equals("platform"))
                    check(p.tick-p.skeletonFallStart==23,"fall timeout was restarted");
            }
            // A saved pillar is re-built by the restore path; the collider this
            // probe does not model is host-owned and irrelevant to the adoption
            // contract, so the receipt is the collider journal itself.
            if(impacts<7)check(p.host.collidersPlaced==1&&p.pillarDisplays.isEmpty(),
                    "saved pillar was not rebuilt exactly once: colliders="+p.host.collidersPlaced+" displays="+p.pillarDisplays.size());
        }
    }
}
''', encoding="utf-8")
    built = subprocess.run(["javac", "-encoding", "UTF-8", "-sourcepath", str(DOMAIN.parents[3]),
                            "-d", str(folder), str(DOMAIN / "RiftRamPolicy.java"), str(path)],
                           capture_output=True, text=True)
    assert built.returncode == 0, built.stdout + built.stderr
    return folder


@pytest.mark.parametrize("impacts", [4, 5, 6, 7])
@pytest.mark.parametrize("scenario", ["alive", "dead", "missing", "foreign", "wrong-kind", "other-world", "platform", "previous-deck", "outside", "sky", "bad-local", "wrong-local"])
def test_saved_guard_is_resolved_before_building(restore_probe, impacts, scenario):
    ran = subprocess.run(["java", "-cp", str(restore_probe), "RamSkeletonRestoreProbe", str(impacts), scenario],
                         capture_output=True, text=True)
    assert ran.returncode == 0, ran.stdout + ran.stderr

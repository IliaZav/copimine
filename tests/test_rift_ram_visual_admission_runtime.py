"""Execute Ram presentation builders and recovery with a detached display host."""
from pathlib import Path
import subprocess
import pytest
from tests.test_wave_navigation_adapter import extract

ROOT = Path(__file__).resolve().parents[1]
DOMAIN = ROOT / "copimine-end-event/src/me/copimine/endevent/domain"
RUNTIME = ROOT / "copimine-end-event/src/me/copimine/endevent/runtime/RiftRamEncounter.java"


@pytest.fixture(scope="module")
def visual_probe(tmp_path_factory):
    folder = tmp_path_factory.mktemp("ram-actual-visual-builders")
    source = RUNTIME.read_text("utf-8")
    gate = extract(source, "void advance()")
    # Execute the complete production admission (armour + physical pillar) before
    # the AI switch that needs live Player bodies. The merged tick drains the
    # durable swarm first, so the cut moves to the second skeleton tick.
    gate = gate[:gate.index("        tickPillarSkeleton(players);")] + "\n    }"
    methods = "\n".join(extract(source, signature) for signature in (
        "void createArmor()", "void addArmor(", "boolean buildPillar()",
        "boolean rebuildPillarDisplays()", "void clearPillarDisplays()", "void refreshMissingDisplays()",
        "boolean pillarDisplaysIntact()", "boolean repairPillarDisplays()",
        "List<PillarLayer> pillarShape()", "static PillarLayer pillarTier(", "static Location layerOrigin(",
    )) + gate
    probe = folder / "RamVisualAdmissionProbe.java"
    probe.write_text(r'''
import java.util.*;
import me.copimine.endevent.domain.RiftRamPolicy;
import me.copimine.endevent.domain.WaveSixTowerPolicy;
public class RamVisualAdmissionProbe {
    record ChargeStun(int endsAt) {}
    final Map<UUID, ChargeStun> chargeStuns=new HashMap<>();
    boolean forgeRestoreBlocked;
    int forgeEscapeStarted = -1;
    boolean rescueRamFromForge(){return false;}
    void retryPendingForgeRestore(){if(forgeRestoreBlocked)suspendForRecovery("forge-terrain-restore-blocked");}
    // The detached probe has no display host; the post-defeat debris frame is
    // exercised by the runtime contract tests, not by these admission probes.
    void updateDebris(){}
    enum Material {NETHERITE_BLOCK, OBSIDIAN, CRYING_OBSIDIAN, MAGMA_BLOCK, DEEPSLATE_TILES,
        POLISHED_BLACKSTONE_BRICKS, CHISELED_POLISHED_BLACKSTONE, GILDED_BLACKSTONE,
        AMETHYST_BLOCK, POLISHED_DEEPSLATE, CRACKED_DEEPSLATE_TILES, DEEPSLATE_BRICKS, SHROOMLIGHT,
        DARK_OAK_PLANKS, CRACKED_POLISHED_BLACKSTONE_BRICKS}
    static class Display {record Brightness(int blockLight, int skyLight) {}
        Transformation transformation;
        void setTransformation(Transformation value){transformation=value;}}
    record Transformation(Vector3f translation, Quaternionf leftRotation, Vector3f scale, Quaternionf rightRotation){}
    static class Quaternionf {
        float angle;
        Quaternionf(){}
        Quaternionf rotateXYZ(float x, float y, float z){angle=x+y+z;return this;}
        public String toString(){return "Quaternionf(" + angle + ")";}
    }
    record PillarLayer(Material material,double x,double y,double z,Vector3f scale,boolean luminous){}
    enum Sound {BLOCK_DEEPSLATE_PLACE}
    record Vector(double x,double y,double z){}
    record Vector3f(float x,float y,float z){
        Vector3f(){this(0,0,0);}
        Vector3f mul(float factor){return new Vector3f(x*factor,y*factor,z*factor);}
        Vector3f transform(Quaternionf q){return this;}
    }
    record Piece(BlockDisplay display,Vector offset,Vector3f size,int section){}
    static class World {void playSound(Location l,Sound s,float v,float p){}}
    static class Location {
        World world;double x,y,z;
        Location(World w){world=w;}
        World getWorld(){return world;}
        public Location clone(){Location n=new Location(world);n.x=x;n.y=y;n.z=z;return n;}
        Location add(double dx,double dy,double dz){x+=dx;y+=dy;z+=dz;return this;}
    }
    static class BlockDisplay {
        final UUID id=UUID.randomUUID();boolean valid=true;Location at;Vector3f size;
        BlockDisplay(Location at,Vector3f size){this.at=at;this.size=size;}
        UUID getUniqueId(){return id;}Location getLocation(){return at.clone();}
        boolean isValid(){return valid;}
        void setBrightness(Display.Brightness brightness){}
        void setTransformation(Transformation value){}
    }
    static class Ravager {Location at;Ravager(World w){at=new Location(w);}
        boolean isValid(){return true;}boolean isDead(){return false;}
        Location getLocation(){return at;}}
    static class Player {}
    static class Host {boolean inArena(Location l){return true;}List<Player> players(){return List.of();}
        boolean active(){return true;}
        // The pillar collider is host-owned and journaled; the probe only has to
        // answer the callback. The runtime still refuses when it returns false.
        int colliderPlacements;
        boolean placePillarCollider(Location centre,int halfWidth,int height){colliderPlacements++;return true;}
        void remove(BlockDisplay display){display.valid=false;}}
    final Host host=new Host();final World world=new World();
    // A09/V7-87: the bolted-armour owner lives in the encounter. These probes
    // never bind a viewer, so the authored plates are drawn and the server
    // panels stay collapsed; the probe copies that switch like a real field.
    boolean serverArmorPanels;
    Ravager ram=new Ravager(world);int tick,impacts,pillarImpacts,nextPillarTick,skeletonSpawns,pillarDisplayFailures;
    UUID pillarId=UUID.randomUUID();Location pillar=new Location(world);
    final List<Piece> armor=new ArrayList<>();final List<BlockDisplay> pillarDisplays=new ArrayList<>();
    // Resting placements of the live shells, recorded by buildPillar() so the
    // crack animation can restore the authored pose.
    final Map<UUID,Location> pillarRestPositions=new HashMap<>();
    int nextStoneBarrageTick;
    boolean closed,completed,pillarSkeletonSpawned, pillarSkeletonDefeated, ramDefeated;
    enum Action {AWAKENING,CHASE,CHARGE,CHARGE_WARNING,STUN,TRAMPLE_WARN,TRAMPLE,RECOVER,DEAD}
    Action action=Action.CHASE;
    void tickAwakening(List<Player> players){}
    void updateDisplays(){}
    void tickSwarms(List<Player> players){}
    int skeletonTicks;
    void tickPillarSkeleton(List<Player> players){skeletonTicks++;}
    // Presentation seam: the pose packet the tick publishes on a cadence.
    void publishPose(){}
    String failure;
    boolean skeletonAlive(){return pillarSkeletonSpawned;}
    void fail(String reason){failure=reason;}
    void suspendForRecovery(String reason){closed=true;failure=reason;}
    boolean refuseDisplays;
    BlockDisplay block(Location l,Material m,Vector3f size){
        if (refuseDisplays) throw new IllegalStateException("display-refused");
        return new BlockDisplay(l,size);
    }
    void clearPillar(){pillarDisplays.clear();pillar=null;pillarId=null;}
    // §6.4–§6.7: raising the finale seeds its defences and manages the forge
    // surface. This probe covers presentation admission, not tower mechanics.
    int nextCannonTick,nextBuildTick,structureSerial;
    void seedTowerDefences(){}
    void refreshForgeSurface(){}
    void refreshForgeTerrain(){}
    void spawnPillarSkeleton(){skeletonSpawns++;pillarSkeletonSpawned=true;}
''' + methods + r'''
    static void check(boolean value,String reason){if(!value)throw new AssertionError(reason);}
    // §6.4 pins one silhouette per stage: two shared base shells plus the live
    // tiers. Stage 0 adds forge/yard/two scaffold bands/deck/four barrels/
    // column/deck/crown; stage 1 loses the barrels; stage 2 loses the bands.
    static int expectedLayers(int hit){
        if(hit<4)return 8;
        if(hit==4)return 14;
        if(hit==5)return 10;
        return 8;
    }
    public static void main(String[] args){
        int hit=Integer.parseInt(args[0]);String mode=args[1];
        if(mode.equals("forge-blocked") || mode.equals("forge-restoring")){
            var p=new RamVisualAdmissionProbe();p.ramDefeated=true;p.pillarSkeletonSpawned=true;
            p.forgeRestoreBlocked=mode.equals("forge-blocked");
            p.advance();
            check(p.closed==p.forgeRestoreBlocked,"only a failed restore suspends the encounter");
            check(p.skeletonTicks==(p.forgeRestoreBlocked?0:1),"the marksman stops ticking after suspension");
            return;
        }
        var p=new RamVisualAdmissionProbe();p.impacts=hit;p.createArmor();
        check(p.armor.size()==RiftRamPolicy.remainingPlates(hit),
                "actual armour builder has "+p.armor.size()+" plates, expected "+RiftRamPolicy.remainingPlates(hit));
        Set<Integer> sections=new HashSet<>();
        for(Piece piece:p.armor) check(piece.section()>hit && sections.add(piece.section()),"duplicate/already-shed plate");
        if(hit==7){p.pillarId=null;p.pillar=null;}
        else {
            check(p.buildPillar(),"pillar builder failed");
            check(p.pillarDisplays.size()==p.expectedLayers(hit),"actual pillar geometry differs from its type");
            double highest=0;
            for(var display:p.pillarDisplays){
                check(display.at.y>=p.pillar.y,"pillar body was buried below the floor anchor");
                highest=Math.max(highest,display.at.y+display.size.y());
            }
            double expected=RiftRamPolicy.pillarSilhouetteHeight(hit);
            check(Math.abs(highest-expected)<.001,"restored pillar has the wrong damage-stage height");
            check(p.skeletonSpawns==(hit<4?0:1),"marksman appears on wrong pillar");
        }
        if(mode.equals("missing") && !p.pillarDisplays.isEmpty())p.pillarDisplays.removeLast();
        if(mode.equals("invalid") && !p.pillarDisplays.isEmpty())p.pillarDisplays.getFirst().valid=false;
        if (mode.equals("initial-refused")) {
            var blocked=new RamVisualAdmissionProbe();
            blocked.impacts=hit;
            blocked.refuseDisplays=true;
            check(!blocked.buildPillar() && blocked.host.colliderPlacements==0,
                    "initial refusal placed an invisible collider");
            return;
        }
        if (!mode.equals("ok")) p.armor.getFirst().display().valid=false;
        UUID originalPillar=p.pillarId;
        p.refuseDisplays=mode.equals("refused") || mode.equals("absent");
        if (mode.equals("absent")) p.pillarDisplays.forEach(display->display.valid=false);
        else if (p.refuseDisplays) p.pillarDisplays.getFirst().valid=false;
        p.tick=19;
        p.advance();
        if (mode.equals("absent")) {
            check(p.closed && "pillar-presentation-unavailable".equals(p.failure),
                    "fully invisible pillar must suspend when its rebuild fails");
            return;
        }
        check(p.failure==null,"visual loss invalidated physical encounter: "+p.failure);
        if (p.refuseDisplays) {
            check(p.pillarDisplays.stream().anyMatch(BlockDisplay::isValid),
                    "refused replacement removed the surviving displays");
            p.refuseDisplays=false;
            p.tick=39;
            p.advance();
        }
        check(p.armor.size()==RiftRamPolicy.remainingPlates(hit),"lost armor section was not rebuilt");
        check(p.armor.stream().allMatch(piece->piece.display().isValid()),"invalid armor display survived");
        if (originalPillar!=null) {
            check(p.pillarDisplays.size()==p.expectedLayers(hit),"lost visuals were not rebuilt");
            check(p.pillarDisplays.stream().allMatch(BlockDisplay::isValid),"invalid display survived");
            check(originalPillar.equals(p.pillarId) && p.host.colliderPlacements==1,
                    "presentation rebuild changed the physical pillar");
            check(p.skeletonSpawns==(hit<4?0:1),"rebuild spawned a second marksman");
        }
    }
}
''', encoding="utf-8")
    result = subprocess.run(["javac", "-encoding", "UTF-8", "-d", str(folder),
        str(DOMAIN / "RiftRamPolicy.java"), str(DOMAIN / "WaveSixTowerPolicy.java"),
        str(DOMAIN / "WaveSixForgePolicy.java"), str(probe)],
        capture_output=True, text=True)
    assert result.returncode == 0, result.stdout + result.stderr
    return folder


@pytest.mark.parametrize("impacts", range(8))
def test_actual_builders_survive_every_armour_and_pillar_stage(visual_probe, impacts):
    result = subprocess.run(["java", "-cp", str(visual_probe), "RamVisualAdmissionProbe", str(impacts), "ok"],
                            capture_output=True, text=True)
    assert result.returncode == 0, result.stdout + result.stderr


@pytest.mark.parametrize("mode", ["forge-blocked", "forge-restoring"])
def test_final_marksman_ticks_only_while_forge_restore_keeps_the_encounter_active(visual_probe, mode):
    result = subprocess.run(["java", "-cp", str(visual_probe), "RamVisualAdmissionProbe", "7", mode],
                            capture_output=True, text=True)
    assert result.returncode == 0, result.stdout + result.stderr


@pytest.mark.parametrize("impacts", [0, 4, 5, 6])
@pytest.mark.parametrize("mode", ["missing", "invalid", "refused", "absent", "initial-refused"])
def test_missing_geometry_is_recovered_without_touching_the_physical_pillar(visual_probe, impacts, mode):
    result = subprocess.run(["java", "-cp", str(visual_probe), "RamVisualAdmissionProbe", str(impacts), mode],
                            capture_output=True, text=True)
    assert result.returncode == 0, result.stdout + result.stderr

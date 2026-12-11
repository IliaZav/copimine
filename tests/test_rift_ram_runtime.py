"""Run production impact/death/cleanup methods with controlled Paper side effects."""
import subprocess
from pathlib import Path
from tests.test_wave_navigation_adapter import extract

ROOT = Path(__file__).resolve().parents[1]
RUNTIME = ROOT/'copimine-end-event/src/me/copimine/endevent/runtime/RiftRamEncounter.java'


def test_pillar_receipts_bounded_adds_and_real_death(tmp_path):
    source = RUNTIME.read_text(encoding='utf-8').replace('    public ', '    private ')
    methods = '\n'.join(extract(source, signature) for signature in [
        'void impact()', 'void died(UUID entity)', 'boolean clearPillar()', 'boolean skeletonAlive()', 'void suspend()',
        'void cleanupDisplays()', 'void cleanupDisplays(boolean preserveActors)', 'void close()', 'void fail(String reason)',
        'void begin(Action next)', 'void clearPillarDisplays()',
        'Map<String,String> snapshot()', 'void restore(Map<String,String> data)',
        'int spireCooldownRemaining(int last, int duration)',
    ])
    probe = r'''
import java.util.*;
import me.copimine.endevent.domain.RiftRamPolicy;
import me.copimine.endevent.domain.RiftRamSwarmPolicy;
import me.copimine.endevent.domain.RiftRamRecoveryPolicy;
import me.copimine.endevent.domain.WaveSixPillarSkeletonPolicy;
import me.copimine.endevent.domain.WaveSixPillarSkeletonPolicy.Movement;
public class RamRuntimeProbe {
  // The recovery decision records whether the last charge actually connected.
  boolean chargeMissed;
  enum Action { AWAKENING, CHARGE, CHASE, STUN, BARRIER_HIT, DEAD, RECOVER, TRAMPLE, TRAMPLE_WARN, CHARGE_WARNING }
  enum Sound { BLOCK_DEEPSLATE_BREAK, BLOCK_ANVIL_BREAK, BLOCK_DEEPSLATE_HIT, ENTITY_IRON_GOLEM_HURT }
  enum Material { NETHERITE_BLOCK }
  static class Entity { boolean valid=true; boolean isValid(){return valid;}boolean isDead(){return !valid;} }
  static class BlockDisplay extends Entity {
    Location at=new Location(new World());
    Location getLocation(){return at;}
  }
  static class Vector { double x,y,z; Vector(double x,double y,double z){this.x=x;this.y=y;this.z=z;} double getX(){return x;} double getY(){return y;} double getZ(){return z;} }
  static class Vector3f { Vector3f(float x,float y,float z){} }
  static class World {
    int spawned;
    void playSound(Location l,Sound s,float v,float p){}
    Endermite spawn(Location at,Class<Endermite> type){spawned++;return new Endermite();}
  }
  static class Location {
    World world; Location(World w){world=w;}
    Location(World w,double x,double y,double z){world=w;}
    public Location clone(){return new Location(world);}
    Location add(double x,double y,double z){return this;}
    World getWorld(){return world;}
    void setY(double y){} double getX(){return 1;}double getY(){return 65;}double getZ(){return 1;}
    float getYaw(){return 0F;}
  }
  static class Ravager extends Entity {
    UUID uuid=UUID.randomUUID(); Location at;
    Ravager(World world){at=new Location(world);}
    Location getLocation(){return at;}
    World getWorld(){return at.world;}boolean isDead(){return !valid;}
  }
  static class Mob extends Entity {}
  static class Endermite extends Mob {
    void setPersistent(boolean b){} void setRemoveWhenFarAway(boolean b){} void setTarget(Object p){}
  }
  static class Skeleton extends Entity {
    UUID skeletonId=UUID.randomUUID(); boolean skeletonValid=true;
    Location at;Skeleton(World world){at=new Location(world);}
    World getWorld(){return at.world;}Location getLocation(){return at;}
    UUID getUniqueId(){return skeletonId;} boolean isValid(){return skeletonValid;}
    boolean isDead(){return !skeletonValid;}
    void setPersistent(boolean b){} void setRemoveWhenFarAway(boolean b){}
    void setRotation(float yaw,float pitch){} void setGravity(boolean g){}
    void setAI(boolean b){}void setAware(boolean b){}
  }
  record Piece(BlockDisplay display,Vector offset,int section){}
  record Debris(BlockDisplay display,Location start,Vector velocity,int born,boolean plate){}
  static class Host {
    int removed,changes,failures;
    boolean storageHealthy=true;
    void remove(Entity e){e.valid=false;removed++;}
    void own(Entity e,boolean combat){}
    List<Object> players(){return List.of();}
    void visualsChanged(){changes++;}
    boolean checkpoint(){return storageHealthy;}
    Location core(){return new Location(new World());}
    int floorY(){return 64;} boolean owns(Entity entity){return true;} boolean inArena(Location at){return true;}
    // The pillar is solid through a host-owned, journaled barrier volume; the
    // encounter never writes terrain itself, so the probe only answers the seam.
    int collidersPlaced;boolean placePillarCollider(Location centre,int halfWidth,int height){collidersPlaced++;return true;}
    boolean clearPillarCollider(){return true;}
    int scalePlayers(){ return players().size(); }
    void fail(String s){failures++;}
    // Presentation seams the runtime calls when the pose or an ability cue moves.
    void abilitySound(Ravager actor,String cue){}
    void pose(Ravager actor,String pose,int durationTicks){}
    void pose(Skeleton actor,String pose,int durationTicks){}
  }
  final Host host=new Host(); final World world=new World();
  Ravager ram=new Ravager(world); Action action=Action.CHARGE;
  int nextChasePlanTick;
  int tick,actionTick,impacts,pillarImpacts,lastCharge,lastStomp,nextPillarTick,pillarDisplayFailures,plateJoltTick;
  void crackPillar(){}
  void clearTowerTrim(){}
  Skeleton pillarSkeleton; UUID pillarSkeletonId;
  boolean pillarSkeletonSpawned,pillarSkeletonDefeated,ramDefeated;
  Movement skeletonMovement=Movement.PLATFORM;
  int skeletonFallStart,skeletonLastHail=-1,skeletonLastRupture=-1,skeletonNextCastTick;
  int skeletonLastTriple=-1,skeletonLastBone=-1,skeletonLastMove=-1,skeletonStep;
  void dropPillarSkeleton(){
    if(WaveSixPillarSkeletonPolicy.shouldFall(impacts,skeletonAlive(),skeletonMovement!=Movement.PLATFORM))
      skeletonMovement=Movement.FALLING;
  }
  void configureSkeletonMovement(){}
  boolean restorableSkeletonLocation(Location at){return true;}
  void restoreSpireClocks(Map<String,String> data){}
  boolean seatSkeletonPlatform(){return true;}
  Set<Integer> detachedSections=new HashSet<>();
  void shedArmorPlate(){
    if(!detachedSections.add(impacts))throw new AssertionError("armor detach repeated for an accepted impact");
  }
  boolean closed,completed,banked;
  // Mirrors the production pillar bookkeeping the extracted clearPillar()
  // resets: a refused final emergence frame and a refused collider rebuild.
  boolean pillarSettlePending,pillarColliderPending;
  UUID pillarId,persistentId,target; Location pillar;Vector direction;
  List<BlockDisplay> pillarDisplays=new ArrayList<>();
  List<Debris> debris=new ArrayList<>();
  final Map<UUID,Mob> swarmActors=new HashMap<>();
  final Map<UUID,Integer> swarmMissingSince=new HashMap<>();
  // Cleanup restores armour plates to where they stood; the probe keeps the same
  // rest ledger so the real cleanupDisplays() body compiles unmodified.
  Map<UUID,Location> pillarRestPositions=new HashMap<>();
  Set<UUID> trampleHits=new HashSet<>(),trampleRoster=new HashSet<>(),chargeHits=new HashSet<>();
  Map<UUID,Integer> chargeStuns=new HashMap<>();
  List<Object> trampleFronts=new ArrayList<>();
  int trampleNextFrontBeat,trampleWarnedBeat=-1;
  // V7 durable pillar swarm: a spent pillar records an owed release that a
  // later admitted spawn drains. Victory waits for every owed release and every
  // live pack actor, so this ledger is part of the real contract.
  static final class SwarmRelease {
    final Location site; final int count; int admitted;
    SwarmRelease(Location site,int count,int admitted){this.site=site;this.count=count;this.admitted=admitted;}
  }
  final Map<Integer,SwarmRelease> swarmReleases=new TreeMap<>();
  final Set<UUID> activeSwarm=new HashSet<>();
  int scalePlayers;
  // §2.4 staged awakening: snapshot()/restore() carry the opening flag and the
  // replayed beats, so the probe mirrors those fields.
  static final int AWAKENING_PILLAR_TICK=30;
  int awakenBeat,awakenRetryAt;Location awakenSite;
  boolean hasPendingSwarms(){return swarmReleases.values().stream().anyMatch(r->r.admitted<r.count);}
  void commitActorProgress(String failure){
    completed=ramDefeated&&pillarSkeletonDefeated&&!hasPendingSwarms()&&activeSwarm.isEmpty();
    if(!host.checkpoint()){completed=false;fail(failure);return;}
    if(completed)cleanupDisplays();
  }
  // Swarm restore is covered by its own runtime probe; here it must not refuse
  // a legitimate restart receipt.
  void restoreSwarmReleases(Map<String,String> data,World world){}
  UUID id(){return ram==null?persistentId:ram.uuid;}
  static class Bukkit { static Entity loaded;static Map<UUID,Entity> guards=new HashMap<>();
    static Entity getEntity(UUID id){return loaded instanceof Ravager r && r.uuid.equals(id)?loaded:guards.get(id);} }
  boolean safeVolume(Location at){return true;}
  boolean pillarSiteSafe(Location at,int impacts){return true;}
  boolean buildPillar(){pillarDisplays.add(new BlockDisplay());return true;}
  // W6 §6.4–§6.7: a cracked finale clears its cannon volley, the construction
  // yard and the forge surface. This probe only exercises the pillar receipts.
  void clearCannonVolley(boolean tell){}
  void collapseStructures(boolean all){}
  void clearForgeSurface(){}
  void clearForgeTerrain(){}
  void cancelSkeletonProjectiles(){}
  Object forgePhase; int forgeBatchId, forgeApplyAt, forgeAttempts, forgeTelegraphBeat;
  boolean forgeRestorePending; int forgeRestoreRetryAt;
  void retryPendingForgeRestore() { forgeRestorePending = false; }
  void clearStoneBarrage(){}
  void createArmor(){}
  // Probe seam: the detached host has no real joint transform; the plate is
  // launched from the Ram's accepted position.
  Location plateWorldLocation(Vector offset,double yaw){return ram.getLocation().clone();}
  int impactsPresented, finalImpactsPresented;
  void presentPillarImpact(Location at,boolean collapsed,boolean finalCollapse){
    impactsPresented++;if(finalCollapse)finalImpactsPresented++;
  }
  void dust(Location at,int n,double a,double b){}
  BlockDisplay block(Location at,Material m,Vector3f size){return new BlockDisplay();}
  Object nearest(Location at,List<Object> players){return null;}
  void hold(){}
  // Presentation heartbeat; the pose itself is asserted by the dedicated rig tests.
  void publishPose(){}
  void raiseTestPillar(){
    if(pillarId!=null)throw new AssertionError("second active pillar");
    pillarId=UUID.randomUUID();pillar=new Location(world);pillarDisplays.add(new BlockDisplay());
    // Mirrors production raisePillar(): a fresh pillar has absorbed nothing.
    pillarImpacts=0;
    if(RiftRamPolicy.isFinalPillar(RiftRamPolicy.pillarOrdinal(impacts))&&!pillarSkeletonSpawned){
      pillarSkeleton=new Skeleton(world);pillarSkeletonId=pillarSkeleton.getUniqueId();
      pillarSkeletonSpawned=true;Bukkit.guards.put(pillarSkeletonId,pillarSkeleton);
    }
  }
  static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
  public static void main(String[] args){
    int plates=RiftRamPolicy.ARMOUR_PLATES;
    RamRuntimeProbe p=new RamRuntimeProbe(); Set<UUID> receipts=new HashSet<>();
    // SUPERSEDED: the retired model gave every impact its own pillar. The roster
    // now holds four ordinary one-hit pillars and one final pillar that absorbs
    // three collisions, so the pillar survives impacts MINOR_PILLARS..REQUIRED-1.
    for(int i=1;i<=plates;i++){
      if(p.pillarId==null) {
        p.raiseTestPillar(); check(receipts.add(p.pillarId),"unique pillar identity");
      }
      Object standing=p.pillarId;
      p.action=Action.CHASE;p.impact();check(p.impacts==i-1,"walking cannot hit");
      p.action=Action.CHARGE;p.banked=false;p.impact();
      check(p.impacts==i,"one impact");
      // The policy's ordinal has advanced after an ordinary collapse; asking
      // remaining hits alone now describes the NEXT pillar, not the one hit.
      boolean pillarCollapsed=i<=RiftRamPolicy.MINOR_PILLARS
              || RiftRamPolicy.impactsRemainingOnPillar(i)==0;
      if(pillarCollapsed) {
        check(p.pillarId==null,"a spent pillar retires");
        check(p.pillarDisplays.isEmpty(),"pillar displays removed");
      } else {
        // The final pillar keeps standing and keeps its own displays.
        check(Objects.equals(p.pillarId,standing),"an unfinished pillar stays standing");
        check(!p.pillarDisplays.isEmpty(),"an unfinished pillar keeps its displays");
      }
      check(p.detachedSections.size()==i&&p.detachedSections.contains(i),
              "one detached plate is dispatched per accepted impact");
      check(p.swarmActors.size()<=RiftRamPolicy.SWARM_CAP,"living elite pack cap");
      p.impact();check(p.impacts==i,"duplicate callback ignored");
      check(p.impactsPresented==i,"impact effect was lost or duplicated");
      check(p.finalImpactsPresented==(i==plates?1:0),"final effect emitted on the wrong impact");
      if(i<plates)check(!p.completed,"impact is not completion");
      if(i<plates){
        if(p.pillarId==null) p.raiseTestPillar();
        Map<String,String> saved=p.snapshot();
        RamRuntimeProbe restored=new RamRuntimeProbe();restored.ram=null;Bukkit.loaded=p.ram;
        restored.restore(saved);
        check(restored.impacts==i&&Objects.equals(restored.id(),p.id()),"restart preserves actor and impacts");
        check(restored.detachedSections.isEmpty(),"restart replayed detached armor");
        check(restored.pillarId.equals(p.pillarId),"restart preserves pillar identity");
        check(restored.pillarImpacts==p.pillarImpacts,"restart preserves how much of the pillar is gone");
        check(restored.action==Action.RECOVER&&!restored.completed,"restart cannot replay stale action");
        // A surviving final pillar retains its local damage between impacts.
      }
    }
    check(p.swarmReleases.size()==RiftRamPolicy.PILLAR_COUNT,
        "every physically destroyed pillar owes exactly one durable swarm release");
    for(Map.Entry<Integer,SwarmRelease> e:p.swarmReleases.entrySet()){
      check(e.getKey()>=1&&e.getKey()<=RiftRamPolicy.PILLAR_COUNT,"swarm release key is a real pillar ordinal");
      check(e.getValue().count>=RiftRamPolicy.SWARM_MIN&&e.getValue().count<=RiftRamPolicy.SWARM_MAX,
          "a pillar's swarm stays inside the bounded pack: "+e.getValue().count);
      check(e.getValue().admitted<=e.getValue().count,"no release over-admits its owed pack");
    }
    check(p.activeSwarm.size()<=RiftRamPolicy.SWARM_CAP,"living swarm never exceeds the shared cap");
    // V7: the final tower owes its own bounded swarm too; it is not silently
    // dropped just because the encounter is about to end.
    RamRuntimeProbe finalPillar=new RamRuntimeProbe();
    finalPillar.impacts=plates-1;finalPillar.raiseTestPillar();
    for(int i=0;i<RiftRamPolicy.SWARM_CAP;i++)finalPillar.activeSwarm.add(UUID.randomUUID());
    finalPillar.impact();
    check(finalPillar.impacts==plates&&finalPillar.swarmReleases.containsKey(RiftRamPolicy.PILLAR_COUNT),
        "the final tower still owes its own bounded swarm");
    check(finalPillar.swarmReleases.get(RiftRamPolicy.PILLAR_COUNT).count>=RiftRamPolicy.SWARM_MIN,
        "a full living cap must not shrink the final tower's durable swarm reservation");
    check(!p.completed,"the final impact alone cannot complete");
    // Victory waits for every owed release and every live pack actor, so drain
    // the ledger before asserting the death contract.
    for(SwarmRelease release:p.swarmReleases.values())release.admitted=release.count;
    check(!p.hasPendingSwarms(),"the drained ledger has no owed release left");
    p.died(UUID.randomUUID());check(!p.completed,"foreign death ignored");
    p.died(p.id());check(!p.completed&&p.ramDefeated,"Ram death deleted a live elite or completed early");
    p.pillarSkeleton.skeletonValid=false;p.died(p.pillarSkeletonId);
    check(p.completed,"both legitimate deaths must complete");
    check(p.debris.isEmpty()&&p.swarmActors.isEmpty(),"final cleanup");
    int removals=p.host.removed;p.died(p.id());check(p.host.removed==removals,"death once");
    RamRuntimeProbe guardFirst=new RamRuntimeProbe();guardFirst.impacts=plates;guardFirst.raiseTestPillar();
    guardFirst.pillarSkeleton=new Skeleton(guardFirst.world);guardFirst.pillarSkeletonId=guardFirst.pillarSkeleton.getUniqueId();
    guardFirst.pillarSkeletonSpawned=true;guardFirst.pillarSkeleton.skeletonValid=false;
    guardFirst.died(guardFirst.pillarSkeletonId);
    check(!guardFirst.completed&&guardFirst.pillarSkeletonDefeated,"guard-first death completed too early");
    guardFirst.died(guardFirst.pillarSkeletonId);guardFirst.died(guardFirst.id());
    check(guardFirst.completed,"guard-first order did not complete");
    RamRuntimeProbe suspended=new RamRuntimeProbe();suspended.impacts=4;suspended.raiseTestPillar();
    Skeleton persistentGuard=suspended.pillarSkeleton;suspended.suspend();
    check(persistentGuard.valid&&persistentGuard.skeletonValid&&suspended.ram.valid,
        "suspend removed a persistent combat actor");
    check(suspended.pillarDisplays.isEmpty(),"suspend kept transient displays");
    RamRuntimeProbe deathSave=new RamRuntimeProbe();deathSave.impacts=plates;deathSave.host.storageHealthy=false;
    deathSave.died(deathSave.id());check(deathSave.closed&&!deathSave.completed,"death save failure completed");
    RamRuntimeProbe early=new RamRuntimeProbe();early.raiseTestPillar();early.died(early.id());
    check(!early.completed&&early.closed&&early.host.failures==1,"premature death recovers");
    early.close();check(early.host.failures==1,"cleanup idempotent");
    RamRuntimeProbe failed=new RamRuntimeProbe();failed.raiseTestPillar();failed.host.storageHealthy=false;failed.impact();
    check(failed.closed&&!failed.completed&&failed.world.spawned==0,"storage failure stops effects and progression");
    RamRuntimeProbe legacy=new RamRuntimeProbe();legacy.ram=null;legacy.restore(Map.of("ram.schema","1"));
    check(legacy.closed&&legacy.host.failures==1&&!legacy.completed,"legacy state cannot become a Ram victory");
    RamRuntimeProbe finished=new RamRuntimeProbe();finished.ram=null;Bukkit.loaded=null;finished.restore(p.snapshot());
    check(finished.completed&&finished.impacts==RiftRamPolicy.REQUIRED_IMPACTS,
        "durable death receipt needs no resurrected actor");
    System.out.println("OK");
  }
'''
    java = tmp_path/'RamRuntimeProbe.java'
    java.write_text(probe+'\n'+methods+'\n}',encoding='utf-8')
    built = subprocess.run(['javac','-d',str(tmp_path),str(ROOT/'copimine-end-event/src/me/copimine/endevent/domain/RiftRamPolicy.java'),
        str(ROOT/'copimine-end-event/src/me/copimine/endevent/domain/RiftRamSwarmPolicy.java'),
        str(ROOT/'copimine-end-event/src/me/copimine/endevent/domain/RiftRamRecoveryPolicy.java'),str(ROOT/'copimine-end-event/src/me/copimine/endevent/domain/WaveSixPillarSkeletonPolicy.java'),str(java)],capture_output=True,text=True)
    assert built.returncode == 0, built.stderr
    ran = subprocess.run(['java','-cp',str(tmp_path),'RamRuntimeProbe'],capture_output=True,text=True)
    assert ran.returncode == 0, ran.stderr


def test_runtime_tick_failure_cleans_up_and_stale_ticks_do_nothing(tmp_path):
    source = RUNTIME.read_text('utf-8').replace('    public ', '    private ')
    method = extract(source, 'void tick()')
    probe = '''public class RamTickProbe {
      boolean closed,completed;int calls,failures;boolean active=true;
      class Host {boolean active(){return active;}} Host host=new Host();
      void advance(){calls++;throw new IllegalStateException("missing-display");}
      void fail(String reason){if(!reason.contains("IllegalStateException"))throw new AssertionError(reason);failures++;closed=true;}
      public static void main(String[] args){
        var p=new RamTickProbe();p.active=false;p.tick();if(p.calls!=0)throw new AssertionError("stale scope");
        p.active=true;p.tick();p.tick();if(p.calls!=1||p.failures!=1||!p.closed)throw new AssertionError("failure cleanup");
      }
    '''
    path=tmp_path/'RamTickProbe.java'
    path.write_text(probe+method+'}',encoding='utf-8')
    built=subprocess.run(['javac','-d',str(tmp_path),str(path)],capture_output=True,text=True)
    assert built.returncode==0,built.stderr
    ran=subprocess.run(['java','-cp',str(tmp_path),'RamTickProbe'],capture_output=True,text=True)
    assert ran.returncode==0,ran.stderr

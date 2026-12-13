"""Catch raw Ravager teleports against the actual owned-entity permit gate."""
import subprocess
from pathlib import Path
from tests.test_wave_navigation_adapter import extract

ROOT = Path(__file__).resolve().parents[1]
DOMAIN = ROOT / 'copimine-end-event/src/me/copimine/endevent/domain'


def test_charge_moves_through_permit_and_refused_move_has_no_hit(tmp_path):
    runtime = (ROOT / 'copimine-end-event/src/me/copimine/endevent/runtime/RiftRamEncounter.java').read_text('utf-8')
    server = (ROOT / 'copimine-end-event/src/me/copimine/endevent/CopiMineEndEvent.java').read_text('utf-8')
    charge = '\n'.join(extract(runtime.replace('    public ', '    private '), signature)
                       for signature in ('void charge(List<Player> players)',
                                         'ChargeContact firstChargeContact(',
                                         'void resolveChargePlayers(',
                                         'static double chargeEntry(',
                                         'static double segmentEntryT(',
                                         'boolean chargeStunned(Player player)'))
    # Execute the complete production admission branch, stopping before the
    # independent arena-placement correction that this flat safe fixture avoids.
    listener = extract(server.replace('    public ', '    private '),
                       'void onOwnedEntityTeleport(EntityTeleportEvent event)')
    listener = listener[:listener.index('        if (activeWave == 6 && event.isCancelled())')] + '\n    }'
    probe = r'''
import java.util.*;
import java.util.logging.Logger;
import me.copimine.endevent.domain.RiftRamPolicy;
import me.copimine.endevent.domain.BossTeleportPermitPolicy;
public class RamChargePermitProbe {
  record Ram() { boolean permitsSpireTeleport(Entity entity,Location target){return false;} }
  Ram riftRam;
  Object currentSpireMovement(Entity entity){return null;}
  static final World WORLD=new World();
  static final String EVENT_KIND_BOSS="boss"; Object keyKind;
  String eventId="attempt"; long generation=9; int activeWave=6;
  Map<UUID,Entity> ownedEntities=new HashMap<>();
  Map<UUID,BossTeleportPermitPolicy.Permit> combatTeleportPermits=new HashMap<>();
  Map<UUID,String> combatTeleportRejectionReasons=new HashMap<>();
  Map<UUID,Long> blockedTeleportLogAt=new HashMap<>();
  static class Vector {
    double x,y,z;Vector(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
    public Vector clone(){return new Vector(x,y,z);}
    Vector multiply(double k){x*=k;y*=k;z*=k;return this;}Vector setY(double v){y=v;return this;}
    Vector subtract(Vector v){x-=v.x;y-=v.y;z-=v.z;return this;}
    double getY(){return y;}
  }
  static class Location {
    double x,y,z;Location(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
    public Location clone(){return new Location(x,y,z);}
    Location add(Vector v){x+=v.x;y+=v.y;z+=v.z;return this;}
    double getX(){return x;}double getY(){return y;}double getZ(){return z;}World getWorld(){return WORLD;}
    Vector toVector(){return new Vector(x,y,z);}
    double distance(Location to){return Math.sqrt((to.x-x)*(to.x-x)+(to.y-y)*(to.y-y)+(to.z-z)*(to.z-z));}
  }
  class Entity {
    UUID uuid=UUID.randomUUID();Location at=new Location(0,65,0);
    UUID getUniqueId(){return uuid;}Location getLocation(){return at;}
    World getWorld(){return WORLD;}
    boolean teleport(Location to){
      EntityTeleportEvent e=new EntityTeleportEvent(this,to);onOwnedEntityTeleport(e);
      if(e.cancelled)return false;at=to;return true;
    }
  }
  class Enderman extends Entity {}
  record BoundingBox(double getMinX,double getMinY,double getMinZ,double getMaxX,double getMaxY,double getMaxZ) {
    public BoundingBox clone(){return this;}
    BoundingBox shift(double x,double y,double z){
      return new BoundingBox(getMinX+x,getMinY+y,getMinZ+z,getMaxX+x,getMaxY+y,getMaxZ+z);
    }
  }
  class Ravager extends Entity {
    BoundingBox getBoundingBox(){return new BoundingBox(at.x-.75,at.y,at.z-.75,at.x+.75,at.y+2.25,at.z+.75);}
  }
  class Player extends Entity {
    double getX(){return at.x;}double getY(){return at.y;}double getZ(){return at.z;}
    boolean isDead(){return false;}
    BoundingBox getBoundingBox(){return new BoundingBox(at.x-.3,at.y,at.z-.3,at.x+.3,at.y+1.8,at.z+.3);}
    Vector getVelocity(){return new Vector(0,0,0);}
    void setVelocity(Vector v){}void addPotionEffect(PotionEffect e){}
  }
  static class EntityTeleportEvent {
    Object entity;Location to;boolean cancelled;
    EntityTeleportEvent(Object e,Location to){entity=e;this.to=to;}
    RamChargePermitProbe.Entity getEntity(){return (RamChargePermitProbe.Entity)entity;}
    Location getTo(){return to;}void setCancelled(boolean v){cancelled=v;}
  }
  enum Sound {BLOCK_AMETHYST_BLOCK_BREAK,ENTITY_RAVAGER_ATTACK,ENTITY_RAVAGER_STEP}
  enum PotionEffectType {BLINDNESS,SLOWNESS}
  record PotionEffect(PotionEffectType type,int ticks,int amp){}
  static class World {
    UUID getUID(){return new UUID(0,1);}
    void playSound(Location l,Sound s,float v,float p){}
  }
  String readString(Entity e,Object key){return "wave";}
  void chargeTell(Player focus,int elapsed){}
  boolean isWaveCombatKind(String kind){return true;}
  boolean isOwnedRitualSphereDestination(Entity e,Location at){return false;}
  Logger getLogger(){return Logger.getLogger("RamChargePermitProbe");}
  Entity pillarSkeleton=new Entity();
  Object skeletonCast=new Object();
  boolean skeletonAlive(){return true;}
  List<Object> hailVolleys=new ArrayList<>();
  int skeletonNextCastTick,nextTowerActionTick;
  class Host {
    void pose(Entity e,String pose,int ticks){}
    int moves,damages;boolean refuse;final Set<Integer> ownedColliderColumns=new HashSet<>();
    boolean ownsStructureCollider(int batchId,World world,int[] cell){return ownedColliderColumns.contains(cell[0]);}
    // The encounter host reports whether the run is still live; a closed
    // encounter must stop consuming charge contacts.
    boolean active(){return true;}
    boolean move(Entity e,Location to){
      moves++;if(refuse)return false;
      long now=System.currentTimeMillis();
      combatTeleportPermits.put(e.uuid,BossTeleportPermitPolicy.issue(eventId,generation,e.uuid.toString(),now,now+10000));
      try{return e.teleport(to);}finally{combatTeleportPermits.remove(e.uuid);}
    }
    boolean damage(Ravager source,Player player,double amount){damages++;return true;}
  }
  Ravager ram=new Ravager();Host host=new Host();Vector direction=new Vector(1,0,0);
  int tick=10,nextPillarTick,recoveries,impacts,lastCharge;boolean banked;
  enum Action {BARRIER_HIT}
  Action action;
  void begin(Action next){action=next;}
  int actionTick;
  // The encounter's own liveness flag: a closed run must not consume contacts.
  boolean closed,completed,ramDefeated,obstructed;
  Set<UUID> chargeHits=new HashSet<>();
  record ChargeStun(UUID world,int endsAt){}
  final Map<UUID,ChargeStun> chargeStuns=new HashMap<>();
  boolean walkLineOpen(Location from,Location to,BoundingBox body,Set<?> blocked){return !obstructed;}
  void recover(){recoveries++;}void impact(){impacts++;}
  static class Construction {boolean wall=true;int batchId;boolean retirePending;List<int[]> cells=List.of();}
  record ChargeContact(double entry,Construction obstacle){}
  final List<Construction> structures=new ArrayList<>();
  boolean retireStructure(Construction obstacle){return true;}
  double pillarEntry=-1D;
  double pillarChargeEntry(Location from,Location to,BoundingBox body){return pillarEntry;}
  static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
  public static void main(String[] args){
    RamChargePermitProbe p=new RamChargePermitProbe();p.ownedEntities.put(p.ram.uuid,p.ram);
    check(!p.ram.teleport(new Location(1,65,0)),"owned raw Ravager teleport must be refused");
    Player player=p.new Player();player.at=new Location(1,65,0);
    p.charge(List.of(player));
    check(p.host.moves==1&&p.ram.at.x>1,"charge must move through internal permit");
    // An accepted contact damages the victim exactly once AND must NOT cancel the
    // committed charge: the victim consumes only its own hit receipt and the Ram
    // continues along the locked segment (a body must not block the pillar run).
    // Asserting recoveries==1 here would re-pin the old cancel-on-hit behaviour.
    check(p.host.damages==1&&p.chargeHits.size()==1&&p.recoveries==0,
          "accepted charge contact damages once without cancelling the charge");
    check(p.combatTeleportPermits.isEmpty(),"permit is released after move");
    check(p.chargeStunned(player),"accepted hit starts the movement hold");
    p.tick+=RiftRamPolicy.CHARGE_STUN_TICKS;
    check(!p.chargeStunned(player),"hold expires at its committed tick");
    RamChargePermitProbe denied=new RamChargePermitProbe();denied.ownedEntities.put(denied.ram.uuid,denied.ram);
    denied.host.refuse=true;Player target=denied.new Player();target.at=new Location(1,65,0);
    denied.charge(List.of(target));
    check(denied.host.moves==1&&denied.ram.at.x==0,"denied move stays put");
    check(denied.recoveries==1&&denied.host.damages==0&&denied.impacts==0,"refused move cannot hit");
    RamChargePermitProbe covered=new RamChargePermitProbe();
    covered.pillarEntry=.7;covered.obstructed=true;covered.nextPillarTick=-100;
    covered.charge(List.of());
    check(covered.impacts==0&&covered.recoveries==1,"foreign cover before the tower prevents progress");
    RamChargePermitProbe barrier=new RamChargePermitProbe();barrier.ownedEntities.put(barrier.ram.uuid,barrier.ram);
    Construction wall=new Construction();wall.cells=List.of(new int[]{1,65,0});wall.retirePending=true;
    barrier.host.ownedColliderColumns.add(1);
    barrier.structures.add(wall);barrier.pillarEntry=.9;barrier.nextPillarTick=-100;
    Player behind=barrier.new Player();behind.at=new Location(1.5,65,0);
    barrier.charge(List.of(behind));
    check(barrier.action==Action.BARRIER_HIT&&barrier.structures.isEmpty(),"auxiliary wall plays the short hit recovery");
    check(barrier.nextTowerActionTick==barrier.tick+50 && barrier.skeletonCast!=null,"cover delays tower");
    check(barrier.impacts==0&&barrier.host.damages==0,"a wall stops the sweep before the victim and primary tower");
    RamChargePermitProbe restored=new RamChargePermitProbe();restored.ownedEntities.put(restored.ram.uuid,restored.ram);
    restored.structures.add(wall);restored.pillarEntry=.7;restored.nextPillarTick=-100;
    restored.charge(List.of());
    check(restored.impacts==1&&restored.action!=Action.BARRIER_HIT,"a restored cell cannot steal the primary impact");
  }
'''
    java = tmp_path / 'RamChargePermitProbe.java'
    java.write_text(probe + charge + listener + '\n}', encoding='utf-8')
    built = subprocess.run(['javac', '-d', str(tmp_path), str(DOMAIN / 'RiftRamPolicy.java'),
                            str(DOMAIN / 'BossTeleportPermitPolicy.java'), str(java)], capture_output=True, text=True)
    assert built.returncode == 0, built.stderr
    ran = subprocess.run(['java', '-cp', str(tmp_path), 'RamChargePermitProbe'], capture_output=True, text=True)
    assert ran.returncode == 0, ran.stderr

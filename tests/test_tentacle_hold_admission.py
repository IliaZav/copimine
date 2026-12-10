"""A rejected hold teleport must cancel admission without resetting player physics."""
from pathlib import Path
import subprocess
from tests.test_boss_phase_damage_transaction_adapter import _method

ROOT = Path(__file__).resolve().parents[1]


def test_hold_preserves_controls_when_protection_or_geometry_refuses_it(tmp_path):
    source = (ROOT/'copimine-end-event/src/me/copimine/endevent/CopiMineEndEvent.java').read_text('utf-8')
    signature = 'private boolean lockTentaclePlayer(' if 'private boolean lockTentaclePlayer(' in source else 'private void lockTentaclePlayer('
    method = _method(source, signature)
    refusal = _method(source, 'private String tentacleLockRefusal(')
    java = tmp_path/'HoldProbe.java'
    java.write_text('''import java.util.*;
public class HoldProbe {
 static final double TENTACLE_GRAB_SOCKET_HEIGHT=2;
 String eventId="event";long generation=1;boolean geometry=true,arena=true,reachable=true,clear=true;
 record State(boolean temporary){}
 static class Controller{State state(UUID id){return new State(true);}}
 Controller tentacleController=new Controller();
 boolean withinTentacleGrabRange(Location a,Location b){return reachable;}
 Location tentacleGrabSocket(ItemDisplay d,Player p){return d.getLocation().add(0,TENTACLE_GRAB_SOCKET_HEIGHT*2.0D,0);}
 boolean guardianContact(Location a,Player p,boolean aiming){return reachable;}
 boolean hasProjectileBlockLineOfSight(Location a,Location b){return clear;}
 static final Object WORLD=new Object();
 static class Vector{}
 static class Location {public Location clone(){return this;} Location add(double x,double y,double z){return this;}
  double getX(){return 0;}double getY(){return 0;}double getZ(){return 0;}}
 static class ItemDisplay {boolean valid=true,dead,owned=true;
  final UUID id=UUID.randomUUID(); UUID getUniqueId(){return id;}
  boolean isValid(){return valid;} boolean isDead(){return dead;} Object getWorld(){return WORLD;}
  Location getLocation(){return new Location();}}
 static class Player {boolean online=true,dead,immune,accepted;int teleports,velocityWrites,fallWrites;
  final UUID id=UUID.randomUUID(); UUID getUniqueId(){return id;}
  boolean isOnline(){return online;} boolean isDead(){return dead;} boolean isInvulnerable(){return immune;}
  Location getLocation(){return new Location();} Location getEyeLocation(){return new Location();}
  Object getWorld(){return WORLD;}boolean teleport(Location p){teleports++;return accepted;}
  void setVelocity(Vector v){velocityWrites++;}void setFallDistance(float v){fallWrites++;}}
 final Map<UUID,UUID> tentacleHeldPlayers=new HashMap<>();
 final Set<UUID> tentacleLockRefusalReported=new HashSet<>();
 static class Log {void info(String message){}}
 final Log LOGGER=new Log();
 Log getLogger(){return LOGGER;}
 boolean isActiveBossParticipant(Player p){return true;}
 boolean ownedBySession(ItemDisplay d,String e,long g){return d.owned;}
 boolean isArenaLocation(Location p){return arena;}
 boolean isSafeTentacleHoldLocation(Location p,Player player){return geometry;}
 public static void main(String[]args){
  var p=new HoldProbe();var display=new ItemDisplay();var player=new Player();
  p.reachable=false;p.lockTentaclePlayer(display,player);
  if(player.teleports!=0)throw new AssertionError("escaped target was captured");
  p.reachable=true;p.clear=false;p.lockTentaclePlayer(display,player);
  if(player.teleports!=0)throw new AssertionError("captured through a wall");
  p.clear=true;p.lockTentaclePlayer(display,player);
  if(player.teleports!=1 || player.velocityWrites!=0 || player.fallWrites!=0)
   throw new AssertionError("rejected teleport still seized player physics");
  player.accepted=true;p.geometry=false;p.lockTentaclePlayer(display,player);
  if(player.teleports!=1)throw new AssertionError("unsafe hold placement was attempted");
  p.geometry=true;p.arena=false;p.lockTentaclePlayer(display,player);
  if(player.teleports!=1)throw new AssertionError("hold escaped the arena");
  p.arena=true;player.immune=true;p.lockTentaclePlayer(display,player);
  if(player.teleports!=1)throw new AssertionError("immune target was captured");
  player.immune=false;display.owned=false;p.lockTentaclePlayer(display,player);
  if(player.teleports!=1)throw new AssertionError("stale actor captured a player");
  display.owned=true;p.lockTentaclePlayer(display,player);
  if(player.teleports!=2 || player.velocityWrites!=1 || player.fallWrites!=1)
   throw new AssertionError("accepted placement did not acquire hold");
 }
''' + method + '\n' + refusal + '\n}', encoding='utf-8')
    built = subprocess.run(['javac','-d',str(tmp_path),str(java)],capture_output=True,text=True)
    assert built.returncode == 0, built.stderr
    run = subprocess.run(['java','-cp',str(tmp_path),'HoldProbe'],capture_output=True,text=True)
    assert run.returncode == 0, run.stderr

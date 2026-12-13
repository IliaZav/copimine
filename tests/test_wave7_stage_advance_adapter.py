"""Execute the production completion adapter with real trial/room state owners."""
from pathlib import Path
import subprocess
from tests.test_wave_navigation_adapter import extract

ROOT=Path(__file__).resolve().parents[1]
SRC=ROOT/'copimine-end-event/src'


def test_sequential_completion_advances_after_durable_cleanup_and_parallel_opens_only_its_room(tmp_path):
    source=(SRC/'me/copimine/endevent/CopiMineEndEvent.java').read_text('utf-8')
    method=extract(source,'void finishNamedRealitySplitTrial(int chamber, String source)')
    method += extract(source, 'boolean tickWave7Handoff(World world, Location core)')
    java=r'''
import java.util.*;
import java.util.logging.Logger;
import me.copimine.endevent.runtime.*;
public class Wave7AdvanceAdapterProbe {
 enum EventPhase { WAVE_7, RECOVERY_REQUIRED }
 enum Sound { BLOCK_BEACON_ACTIVATE, BLOCK_RESPAWN_ANCHOR_DEPLETE } enum SoundCategory { PLAYERS, HOSTILE }
 enum Particle { END_ROD, REVERSE_PORTAL }
 static class World {void playSound(Location at,Sound sound,SoundCategory category,float volume,float pitch){} }
 static class Location { World getWorld(){return new World();}
 public Location clone(){return new Location();}
 Location add(double x,double y,double z){return this;} }
 static class Entity {}
 static class Player { boolean isOnline(){return true;}Location getLocation(){return new Location();}
 void playSound(Location p,Sound s,SoundCategory c,float v,float pitch){} }
 static class Bukkit {static Entity getEntity(UUID id){return null;}static Player getPlayer(UUID id){return null;} }
 final RealitySplitChamberController realitySplitChamberController=new RealitySplitChamberController();
 final RealitySplitTrialController realitySplitTrialController=new RealitySplitTrialController();
 final Set<UUID> realitySplitTrialEntityUuids=new HashSet<>();
 final Map<UUID,Entity> ownedEntities=new HashMap<>();
 Object keyChamberId=new Object();long generation=7;String eventId=UUID.randomUUID().toString();
 EventPhase phase=EventPhase.WAVE_7;boolean durable=true,namedWave7InitialActorCreation;
 Location namedEchoOrdinaryCore;int saves,starts,opens,cleanups;
 long eventTickCounter=0L;
 record Wave7Handoff(long generation,RealitySplitTrialController.NamedTrial trial,long opensAt,long expiresAt,long nextAttemptAt){}
 Wave7Handoff wave7Handoff;
 boolean refuseActor, testWaveFrontVisualMode, absent;
 List<Integer> activeWaveParticipants(){return absent?List.of():List.of(1);}
 int handoffAttempts;
 /** Open the Warden handoff through the real receipt path and drive the live clock. */
 long openWardenHandoff(){
  defeat(0,RealitySplitTrialController.NamedTrial.WARDEN);
  check(wave7Handoff!=null,"a durable advance opens one handoff");
  long opened=wave7Handoff.opensAt();
  for(int i=0;i<400&&wave7Handoff!=null;i++){eventTickCounter+=5L;tickWave7Handoff(new World(),new Location());}
  return opened;
 }
 boolean isArenaLocation(Location at){return true;}
 void spawnEventParticle(Location at,Particle p,int count,double x,double y,double z,double speed){}
 /** Advance the real encounter clock in its live steps of five until the deadline. */
 void driveLiveClock(int maxTicks){
  for(int i=0;i<maxTicks&&wave7Handoff!=null;i++){eventTickCounter+=5L;tickWave7Handoff(new World(),new Location());}
 }
 void settleHandoff(){
  check(wave7Handoff!=null,"next stage must own a handoff");
  driveLiveClock(64);
 }
 boolean saveStateSync(){saves++;return durable;}void saveStateAsync(){}
 int readInt(Entity e,Object key,int fallback){return fallback;}
 void removeRealitySplitTrialEntity(UUID id,String why){cleanups++;}
 void openCompletedRealitySplitRoom(int chamber,int count){opens++;}
 void releaseCompletedNamedEchoStage(String why){cleanups++;}
 void enterNamedRealitySplitRecovery(String why){recoveryReason=why;phase=EventPhase.RECOVERY_REQUIRED;}
 String recoveryReason="";
 Location coreCombatAnchorLocation(){return new Location();}
 UUID parseUuidOrNull(String id){return UUID.fromString(id);}
 RealitySplitTrialController.NamedTrial currentNamedRealitySplitTrial(){return realitySplitTrialController.namedTrial(0).trial();}
 boolean ensureNamedRealitySplitTrialRoom(World world,Location core,RealitySplitTrialController.NamedTrialState trial){
  starts++;
  // The real pass only builds actors in the live phase and returns false when
  // it had nothing to present; a probe that always returned true hid a refused
  // Echo start behind a fabricated success.
  if(phase!=EventPhase.WAVE_7 || refuseActor) return false;
  return realitySplitTrialController.presentableNamedTrials().size()==1;
 }
 Logger getLogger(){return Logger.getLogger("wave7-advance");}
 static void check(boolean value,String why){if(!value)throw new AssertionError(why);}
 void begin(int players){
  var roster=new ArrayList<UUID>();for(int i=0;i<players;i++)roster.add(new UUID(0,i+1));
  realitySplitChamberController.beginWave7(generation,roster);
  realitySplitTrialController.beginNamed(UUID.fromString(eventId),generation,
    realitySplitChamberController.assignment(),RealitySplitTrialController.sequentialRoute());
 }
 void defeat(int room,RealitySplitTrialController.NamedTrial trial){
  check(realitySplitTrialController.namedTrial(room)!=null&&realitySplitTrialController.namedTrial(room).trial()==trial,"trial under test is the live one");
  // The owner-bound Echo completes through its per-owner duel receipt, not the
  // generic actor death receipt every other stage uses.
  boolean echoTrial = trial == RealitySplitTrialController.NamedTrial.PERSONAL_ECHO;
  int owners = echoTrial ? realitySplitTrialController.namedTrial(room).owners().size() : 0;
  int echoDead=0;
  if(echoTrial) for(UUID owner:new ArrayList<>(realitySplitTrialController.namedTrial(room).owners())){
    if(realitySplitTrialController.completePersonalEcho(echoDeath(room,owner)))echoDead++;
  }
  boolean recorded = echoTrial ? echoDead==owners
    : realitySplitTrialController.completeNamedActor(UUID.fromString(eventId),generation,room,trial);
  check(recorded,"real death receipt");
  finishNamedRealitySplitTrial(room,"real-death");
 }
 RealitySplitTrialController.EchoCompletionReceipt echoDeath(int room,UUID owner){
  // Admit the owner's copy exactly as the live admission does: the duel stores
  // the copy's scaled maximum, and only then can a death on it be authoritative.
  var duel=realitySplitTrialController.namedSnapshot().personalEchoDuels().get(room).get(owner);
  // The replica receipt is the owner's own 41 slots plus one reserved empty
  // slot, exactly what the live admission builds.
  var source=new ArrayList<me.copimine.endevent.domain.wave7.EchoLoadoutState.Item>();
  for(int i=0;i<41;i++)source.add(new me.copimine.endevent.domain.wave7.EchoLoadoutState.Item(
    "AIR",0,0,0,Map.of(),"",false));
  var replica=me.copimine.endevent.domain.wave7.EchoLoadoutState.create(
    duel.eventId(),duel.attemptGeneration(),duel.duelId(),duel.ownerUuid(),source,0);
  double copyMax=me.copimine.endevent.domain.EchoScalingPolicy.copyMaxHealth(20.0D);
  var actor=new me.copimine.endevent.runtime.RealitySplitEchoDuelState.ActorState(
    UUID.randomUUID(),copyMax,copyMax,me.copimine.endevent.runtime.RealitySplitEchoDuelState.ActorLifecycle.ALIVE,
    0L,1L,0L,0L,0L,0L,0L,0L,0L,0L);
  var admitted=duel.withActor(duel.runtimeGeneration(),20.0D,
    20.0D,0L,actor,
    duel.revision()+1L,duel.replicaRevision(),replica.encode(),
    me.copimine.endevent.domain.wave7.EchoBehaviorStrategy.from(
      new me.copimine.endevent.domain.wave7.EchoBehaviorStrategy.ProfileCounts(
        0L,0L,0L,0L,0L,0L,0,false,1.0D,0L,0L,500,500,500,20,500,20,20)));
  check(realitySplitTrialController.registerPersonalEchoDuel(admitted),"owner duel admitted");
  return realitySplitTrialController.receiptForConfirmedActorDeath(
    UUID.fromString(eventId),generation,room,owner,actor.actorUuid());
 }
 /**
  * V7-79: the live clock steps by five and real ticks are irregular, so the due
  * time is only reachable as an overshoot. The old modulo guard never fired.
  */
 static void liveClockCases(){
  for(long[] steps:new long[][]{{5L},{7L,3L,11L},{20L,5L,1L,5L}}){
   var probe=new Wave7AdvanceAdapterProbe();probe.begin(2);
   long opened=probe.openWardenHandoff();
   check(probe.wave7Handoff==null,"the due admission closed the handoff");
   check(probe.starts>=1,"the due admission created the next actor: starts="+probe.starts);
   check(probe.phase==EventPhase.WAVE_7,"a due admission is not a timeout: "+probe.recoveryReason);
   check(probe.eventTickCounter>=opened,"the clock really reached the due time");
  }
  var reconnect=new Wave7AdvanceAdapterProbe();reconnect.begin(2);
  reconnect.testWaveFrontVisualMode=true; reconnect.absent=true;
  reconnect.openWardenHandoff();
  check(reconnect.wave7Handoff!=null&&reconnect.starts==0,"no sandbox admission while offline");
  reconnect.absent=false;reconnect.driveLiveClock(8);
  check(reconnect.wave7Handoff==null&&reconnect.starts==1,"one admission after reconnect");
  var timeout=new Wave7AdvanceAdapterProbe();timeout.begin(2);
  timeout.refuseActor=true;
  long deadline=timeout.openWardenHandoff();
  timeout.driveLiveClock(400);
  check(timeout.wave7Handoff==null&&timeout.phase==EventPhase.RECOVERY_REQUIRED,
    "unreachable site reaches its deadline: clock="+timeout.eventTickCounter+" deadline="+deadline);
  check(timeout.recoveryReason.startsWith("WAVE7_SEQUENTIAL_NEXT_ACTOR_TIMEOUT"),timeout.recoveryReason);
 }
 public static void main(String[] args){
  liveClockCases();
  for(int size:new int[]{2,3}){
   var p=new Wave7AdvanceAdapterProbe();p.begin(size);
   p.defeat(0,RealitySplitTrialController.NamedTrial.WARDEN);
   check(p.realitySplitTrialController.namedTrial(0).trial()==RealitySplitTrialController.NamedTrial.PERSONAL_ECHO,"route step two is the owner-bound Echo: "+p.realitySplitTrialController.namedTrial(0).trial());
   check(p.starts==0&&p.wave7Handoff!=null,"do not create Echo inside the Warden death callback");
   p.settleHandoff();
   check(p.starts==1&&p.opens==0&&!p.realitySplitChamberController.allChambersComplete(7),"no premature chamber completion");
   p.finishNamedRealitySplitTrial(0,"duplicate");check(p.starts==1,"duplicate cannot advance active stage");
   p.defeat(0,RealitySplitTrialController.NamedTrial.PERSONAL_ECHO);
   p.settleHandoff();
   check(p.phase==EventPhase.WAVE_7&&p.realitySplitTrialController.namedTrial(0)!=null,
     "Echo completion leaves the event live: phase="+p.phase+" start="+p.starts+" open="+p.opens+" why="+p.recoveryReason);
   p.defeat(0,RealitySplitTrialController.NamedTrial.MOBILE_MARKSMAN);
   p.settleHandoff();
   check(p.realitySplitTrialController.namedTrial(0).trial()==RealitySplitTrialController.NamedTrial.RIFT_ARCHMAGE,"all four trials remain required");
   check(p.starts==3&&p.opens==0&&!p.realitySplitTrialController.allComplete(7),"Archmage cannot be skipped");
  }
  var failed=new Wave7AdvanceAdapterProbe();failed.begin(2);failed.durable=false;
  failed.defeat(0,RealitySplitTrialController.NamedTrial.WARDEN);
  check(failed.phase==EventPhase.RECOVERY_REQUIRED&&failed.starts==0&&failed.opens==0,"failed checkpoint blocks access and next actor");
  var retry=new Wave7AdvanceAdapterProbe();retry.begin(2);
  retry.defeat(0,RealitySplitTrialController.NamedTrial.WARDEN);retry.refuseActor=true;
  retry.driveLiveClock(16);
  check(retry.wave7Handoff!=null && retry.phase==EventPhase.WAVE_7&&retry.starts>=2,
    "transient refusal retains the durable stage: starts="+retry.starts+" why="+retry.recoveryReason);
  retry.refuseActor=false;
  retry.driveLiveClock(8);
  check(retry.wave7Handoff==null && retry.starts>=3&&retry.phase==EventPhase.WAVE_7,
    "successful retry admits the next actor once: starts="+retry.starts+" why="+retry.recoveryReason);
  for(int size:new int[]{4,5,10,11,20}){
   var p=new Wave7AdvanceAdapterProbe();p.begin(size);
   // One open arena at every party size. A large party changes how many
   // bodies the room holds, never how many rooms exist: the retired
   // four-sector split produced the parallel route the contract forbids.
   check(p.realitySplitChamberController.assignment().chamberCount()==1,"one open arena at every party size");
   check(p.realitySplitTrialController.presentableNamedTrials().size()==1,"one sequential trial is live");
   check(p.opens==0&&p.starts==0,"a fresh arena has neither opened nor advanced");
   p.defeat(0,RealitySplitTrialController.NamedTrial.WARDEN);
   p.settleHandoff();
   check(p.starts==1&&p.opens==0,"the completed stage starts the next actor in the same arena");
   check(p.realitySplitTrialController.presentableNamedTrials().size()==1,"the single room keeps one live trial");
   check(!p.realitySplitTrialController.allComplete(7),"one actor death cannot finish the encounter");
  }
 }
'''
    path=tmp_path/'Wave7AdvanceAdapterProbe.java';path.write_text(java+method+'}',encoding='utf-8')
    built=subprocess.run(['javac','-encoding','UTF-8','-sourcepath',str(SRC),'-d',str(tmp_path),str(path)],capture_output=True,text=True)
    assert built.returncode==0,built.stderr
    result=subprocess.run(['java','-cp',str(tmp_path),'Wave7AdvanceAdapterProbe'],capture_output=True,text=True)
    assert result.returncode==0,result.stderr

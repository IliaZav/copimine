package me.copimine.fabric.event;
import me.copimine.fabric.RiftMobs;
import net.minecraft.server.level.*;
import java.util.*;
import java.util.stream.*;
/** Server-only, scoped to the current native encounter. Geometry and hit resolution stay in the original attacks. */
public final class PhaseIVTempo {
 private static UUID bossId;
 private static long gen=Long.MIN_VALUE,ringRetry,raidRetry;
 private static final Map<UUID,Long> focused=new HashMap<>();
 private static void track(RiftService s,RiftMobs.Guardian b){
  if(gen!=s.bossGeneration()||!b.getUUID().equals(bossId)){gen=s.bossGeneration();bossId=b.getUUID();ringRetry=raidRetry=Long.MIN_VALUE;focused.clear();}
 }
 private static long stamp(ServerPlayer p){return focused.getOrDefault(p.getUUID(),Long.MIN_VALUE);}
 private static int team(){RiftService s=RiftService.get();if(s==null)return 1;int n=0;for(ServerPlayer p:s.bossPlayers())if(RaidHands.valid(s,s.bossWorld(),p))n++;return Math.max(1,n);}
 static void order(List<ServerPlayer> p,RiftMobs.Guardian b){GuardianFlow.rotate(p,b);if(b.phase()!=3)return;track(RiftService.get(),b);p.sort(Comparator.comparingLong(PhaseIVTempo::stamp));}
 static void committed(RiftMobs.Guardian b,ServerPlayer p){GuardianFlow.committed(b,p);if(b.phase()!=3)return;RiftService s=RiftService.get();track(s,b);focused.put(p.getUUID(),s.bossTick());}
 static Optional<ServerPlayer> chooseHand(Stream<ServerPlayer> candidates,Comparator<ServerPlayer> nativeDistance){return candidates.min(Comparator.comparingLong(PhaseIVTempo::stamp).thenComparing(nativeDistance).thenComparing(ServerPlayer::getUUID));}
 static void handBegan(RiftMobs.Guardian b,int id,int ticks){b.cast(id,ticks);var s=RiftService.get();track(s,b);if(CompactHands.target!=null)focused.put(CompactHands.target,s.bossTick());}
 static boolean busy(LastSealController c){return c.active()||RiftService.get().bossTick()<c.nextReady;}
 static int handRest(LastSealController.Family f){return team()>=2?14:56;}
 static int rest(int original){if(original==LastSealController.Family.GRAB_THROW.cooldown)return team()>=2?54:112;if(original==LastSealController.Family.RING_WAVES.cooldown)return 1530;return AliveDuel.rest(original);}
 static int gap(int nativeGap){return Math.max(12,Math.min(18,AliveDuel.gap(nativeGap)));}
 static int repeat(LastSealController.Family f){return f==LastSealController.Family.GRAB_THROW?220:f.cooldown;}
 static void prepare(LastSealController c,ServerLevel w,RiftMobs.Guardian b,Map<LastSealController.Family,Long> ready){
  SectorRift.tick(c,w,b);
  var s=RiftService.get();if(b.phase()!=3||!s.bossVulnerable(b)||s.bossWorld()!=w||c.active()||CompactHands.grip!=null||AbyssalSpecials.activeFamily()!=0)return;
  track(s,b);long now=s.bossTick();var ring=LastSealController.Family.RING_WAVES;
  if(now<c.nextReady||(now&3L)!=0)return;
  var grab=LastSealController.Family.GRAB_THROW;boolean dueRing=now>=ringRetry&&now>=ready.getOrDefault(ring,0L);boolean dueGrab=now>=raidRetry&&now>=ready.getOrDefault(grab,0L);if(!dueRing&&!dueGrab)return;
  var a=s.bossArena();if(a==null)return;
  var players=s.bossPlayers().stream().filter(p->RaidHands.valid(s,w,p)&&!p.hasDisconnected()&&Math.abs(p.getY()-a.y())<=6&&a.distanceSqr(p.getX(),p.getZ())<=a.radius()*(double)a.radius()&&b.hasLineOfSight(p)).sorted(Comparator.comparingLong(PhaseIVTempo::stamp).thenComparing(ServerPlayer::getUUID)).toList();
  if(players.isEmpty())return;
  if(dueRing){
   ringRetry=now+50;
   if(RaidHands.start(c,w,b,players.getFirst(),ring)){s.checkpointSeal();return;}
  }
  if(dueGrab){
   raidRetry=now+24;
   for(var p:players)if(c.eligible(grab,p,b)&&RaidHands.start(c,w,b,p,grab)){s.checkpointSeal();return;}
  }
 }
}

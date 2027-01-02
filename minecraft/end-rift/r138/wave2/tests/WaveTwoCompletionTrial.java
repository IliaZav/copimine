package me.copimine.fabric.event;
import java.nio.file.*;import java.util.*;
import me.copimine.fabric.RiftMobs;import me.copimine.endevent.domain.EventPhase;import me.copimine.fabric.anticheat.FixturePeer;
import net.fabricmc.api.DedicatedServerModInitializer;import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.server.MinecraftServer;import net.minecraft.server.level.ServerPlayer;import net.minecraft.world.phys.Vec3;

public final class WaveTwoCompletionTrial implements DedicatedServerModInitializer {
 static final int PRESENT=1<<23; static final boolean EXPECT=Boolean.getBoolean("copimine.test.w2feedback");
 final PersonalWaveReviewServer f=new PersonalWaveReviewServer(); final RiftService r=RiftService.get();
 final List<PersonalWaveReviewServer.Peer> peers=new ArrayList<>(); PersonalWaveReviewServer.Peer guest;
 final Map<UUID,Integer> deaths=new HashMap<>(),idx=new HashMap<>();final Map<UUID,UUID> owners=new HashMap<>();final Set<UUID> dead=new HashSet<>();
 final Map<UUID,Set<Integer>> seen=new HashMap<>();int pauseStart=-1, pauseKills, pauseOther;long pauseMask;boolean pauseDone,baselineRejected,awayCue,wentBack; final Set<UUID> marked=new HashSet<>(); int step,at,start,elapsed,gameEnd,post,guestStart; boolean done,independent,foreign,stagger,checkedBoundary; long wall;
 void req(boolean b,String why){if(!b)throw new AssertionError(why);}
 public void onInitializeServer(){req(Files.exists(Path.of("loopback-fixture.marker"))&&Boolean.getBoolean("copimine.ac.testMode"),"disposable only");ServerTickEvents.END_SERVER_TICK.register(this::tick);ServerLivingEntityEvents.AFTER_DEATH.register((e,d)->{if(e instanceof RiftMobs.Riftling m&&m.role()==2){req(d.getEntity() instanceof ServerPlayer,"missing owner");var who=((ServerPlayer)d.getEntity()).getUUID();req(who.equals(owners.get(e.getUUID()))&&dead.add(e.getUUID()),"foreign / duplicate receipt");deaths.merge(who,1,Integer::sum);}});}
 int kills(PersonalWaveReviewServer.Peer q){return deaths.getOrDefault(q.p.getUUID(),0);}
 void inspect(PersonalWaveReviewServer.Peer q,boolean isGuest){var uid=q.p.getUUID();int from=idx.getOrDefault(uid,0);
  for(int i=from;i<q.bossStates.size();i++){var wire=q.bossStates.get(i);if((wire.flags()&PRESENT)==0)continue;
   req(!isGuest&&wire.wave()==2&&wire.phase().equals("WAVE_2"),"stale / guest receipt"); int group=wire.flags()>>>20&3,remain=wire.flags()>>>8&63,quota=wire.flags()>>>14&63;
   req(group<3&&quota==new int[]{20,28,36}[group]&&remain>=0&&remain<=quota,"bad owner progress");
   int count=new int[]{0,20,48}[group]+quota-remain;
   req(count<=kills(q)&&kills(q)-count<9,"wire disagrees with physical owner kills: wire="+count+" kills="+kills(q));
   if((wire.flags()&(1<<22))!=0){if(q==peers.getFirst()&&pauseStart>=0&&!pauseDone){req(count==pauseKills,"wrong paused numerator");awayCue=true;}else{req(!isGuest,"guest return cue");}}
   else if(pauseDone&&q==peers.getFirst()&&count>=pauseKills)wentBack=true;
   seen.computeIfAbsent(uid,k->new HashSet<>()).add(count);
  } idx.put(uid,q.bossStates.size());}
 void tick(MinecraftServer s){if(done||s.getTickCount()<25)return;try{int now=s.getTickCount();
  for(var q:peers){FixturePeer.respond(q.p,q.c,false);f.drain(q);q.p.doTick();inspect(q,false);req(q.p.isAlive(),"fixture died");q.p.setHealth(q.p.getMaxHealth());q.p.getFoodData().setFoodLevel(20);}if(guest!=null){FixturePeer.respond(guest.p,guest.c,false);f.drain(guest);guest.p.doTick();inspect(guest,true);}
  if(step==0){f.build(s);step=1;at=now;return;}
  if(step==1){if(now-at<50)return;for(int i=0;i<2;i++){var q=f.connect(s,"WaveLab"+i,new Vec3(i*6+.5,63,.5));f.kit(q.p);peers.add(q);}step=2;at=now;return;}
  if(step==2){if(now-at<80)return;req(r.wave(peers.getFirst().p,2)==1&&r.state().roster.size()==2,"W2 start/signed roster");
   guest=f.connect(s,"WaveGuest",new Vec3(12.5,63,.5));s.getCommands().performPrefixedCommand(s.createCommandSourceStack(),"tick rate 100"); step=3;start=now;wall=System.nanoTime();return;}
  if(step==4){req(f.living().isEmpty()&&WaveTwoPersonal.nativeLive()==0,"respawn after quota");if(now-post<100)return;
   for(var q:peers){var seenCounts=seen.getOrDefault(q.p.getUUID(),Set.of());if(EXPECT){req(seenCounts.contains(76)&&seenCounts.contains(83)&&seenCounts.contains(84)&&seenCounts.contains(64),"missing exact release-sensitive HUD numbers: "+seenCounts);}
   else req(seenCounts.isEmpty(),"baseline already published private count");}
   req(dead.size()==168&&foreign&&stagger&&checkedBoundary&&pauseDone&&(EXPECT?awayCue&&wentBack&&independent:baselineRejected),"mandatory controls: complete="+pauseDone+" cue="+awayCue+" resumed="+wentBack);
   System.out.println("W2_R138_PASS expectHUD="+EXPECT+" counts="+deaths+" registeredPhysicalDeaths="+dead.size()+" actualMeleePacketsWithHits="+f.hitCount+" foreignRejected="+foreign+" membershipGate="+stagger+" boundary64="+checkedBoundary+" ownerWireIndependent="+independent+" boundaryPauseTicks=2505 boundaryLiveCleared="+EXPECT+" publishedAwayCue="+awayCue+" genuineResume="+pauseDone+" postCompletionTicks=100 waveEndedAtTicks="+elapsed+" wallSeconds="+((System.nanoTime()-wall)/1.e9)+" HUD="+seen);done=true;s.halt(false);return;}
  if(r.phase()==EventPhase.INTERMISSION_2){for(var q:peers)req(kills(q)==84,"early transition "+kills(q));elapsed=now-start;post=now;step=4;return;}
  req(r.phase()==EventPhase.WAVE_2&&now-start<14500,"wave timeout phase="+r.phase()+" kills="+deaths);
  var live=f.living();for(var m:live){var own=WaveTwoPersonal.ownerId(m);req(own!=null,"missing owner");owners.put(m.getUUID(),own);}
  for(int i=0;i<peers.size();i++){var q=peers.get(i);int k=kills(q);var own=live.stream().filter(e->q.p.getUUID().equals(WaveTwoPersonal.ownerId(e))).toList();req(own.size()<=8,"personal active cap");
   if(i==0&&!pauseDone&&k>=52&&k<64){
    var uid=q.p.getUUID(); String key="w2.personal."+uid;long current=r.state().cooldowns.getOrDefault(key,0L);
    if(pauseStart<0){pauseStart=now;pauseKills=k;pauseMask=current;pauseOther=kills(peers.get(1));
     req(!own.isEmpty()&&r.participant(q.p),"must start crossing from legal combat with actors");
     q.p.connection.teleport(-18.5,63,-18.5,0,0);f.drain(q);req(!r.participant(q.p),"crossed combat edge");
     System.out.println("W2_R138_EDGE_START ownerKills="+k+" other="+pauseOther+" radius="+r.arena().radius()+" distanceSquared="+r.arena().distanceSqr(q.p.getX(),q.p.getZ()));}
    int t=now-pauseStart;
    if(t<2505){
     req(k==pauseKills&&current==pauseMask&&!r.state().cooldowns.containsKey("w2.personal.failed."+uid),"away changed receipt or timed player out");
     if(t>3){if(EXPECT)req(own.isEmpty(),"private combat alive beyond hit boundary");
      else if(!own.isEmpty()){var victim=own.getFirst();float hp=victim.getHealth();req(!WaveTwoPersonal.allowAttack(victim,q.p),"baseline boundary unexpectedly playable");
       if(t==5){q.p.connection.handleAttack(new net.minecraft.network.protocol.game.ServerboundAttackPacket(victim.getId()));req(victim.getHealth()==hp,"boundary strike accepted");}baselineRejected=true;}}
     continue;
    }
    req(kills(peers.get(1))>pauseOther&&(!EXPECT||awayCue),"others stopped during step-away / cue missing");
    q.p.connection.teleport(.5,63,.5,0,0);f.drain(q);req(r.participant(q.p)&&k==pauseKills,"failed reentry");pauseDone=true;
    System.out.println("W2_R138_EDGE_RETURN unchangedMask="+(pauseMask==current)+" heldKills="+k+" otherKills="+kills(peers.get(1))+" genuineReturn=true heldTicks="+t);
   }
   if(k==84){req(own.isEmpty(),"owner received skeletons past 36");if(kills(peers.get(1-i))<84)stagger=true;continue;}
   if(i==1&&kills(peers.getFirst())<16)continue;
   if(!r.participant(q.p)&&!q.p.isSpectator()){q.p.connection.teleport(.5,63,.5,0,0);f.drain(q);}if(own.isEmpty())continue;
   var m=own.stream().min(Comparator.comparingDouble(e->e.distanceToSqr(q.p))).orElseThrow();
   if(!foreign){var attacker=peers.get(1-i).p;float hp=m.getHealth();req(!m.hurtServer(f.w,f.w.damageSources().playerAttack(attacker),1)&&m.getHealth()==hp,"foreign damage allowed");foreign=true;}
   // Hold exact checkpoints for two network sync windows before next real survival strike.
   if(k==64||k==76||k==83){long marker=((long)i<<16)|k;long last=gate.computeIfAbsent(marker,z->(long)now);if(now-last<45)continue;if(k==64)checkedBoundary=true;}
   if(i==1&&kills(peers.getFirst())>=76&&k<76&&now%3!=0)continue;
   if(!r.bossParticipant(q.p)||q.p.distanceTo(m)>2.9||!q.p.hasLineOfSight(m)){double dx=m.getX()-.5,dz=m.getZ()-.5,n=Math.max(1,Math.hypot(dx,dz));q.p.connection.teleport(.5+Math.min(n-1.6,22.0)*dx/n,63,.5+Math.min(n-1.6,22.0)*dz/n,q.p.getYRot(),0);f.drain(q);}
   f.fightAt(q,m,true);
  }
  if(EXPECT&&seen.containsKey(peers.getFirst().p.getUUID())&&seen.containsKey(peers.get(1).p.getUUID())&&Math.abs(kills(peers.getFirst())-kills(peers.get(1)))>=5)independent=true;
  if((now-start)%600==0)System.out.println("W2_R138_TICK t="+(now-start)+" real="+deaths+" live="+live.size());
 }catch(Throwable e){System.err.println("W2_R138_FAIL "+r.statusLine()+" kills="+deaths);e.printStackTrace();done=true;s.halt(false);}}
 final Map<Long,Long> gate=new HashMap<>();
}
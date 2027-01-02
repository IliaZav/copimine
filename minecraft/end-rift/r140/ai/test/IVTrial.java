package me.copimine.fabric.event;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.impl.networking.RegistrationPayload;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.phys.Vec3;
import me.copimine.fabric.*;
import me.copimine.fabric.anticheat.FixturePeer;
import java.nio.file.*;import java.util.*;
public final class IVTrial implements DedicatedServerModInitializer {
 final PersonalWaveReviewServer f=new PersonalWaveReviewServer(); final RiftService r=RiftService.get(); final List<PersonalWaveReviewServer.Peer> pp=new ArrayList<>(); final Set<UUID> whom=new HashSet<>(); int step,at,begin=-1,casts,rings,passes,hand,grabs,drop,prevWave,lastEnd=-1;int resolved,firstRing=-1,oneTick,handResolved,grabsResolved,ringResolved,lastStart; boolean warned=false;Object previous;boolean done;final boolean trans=Boolean.getBoolean("r140.trans");boolean pushed=false;final boolean blocked=Boolean.getBoolean("r140.blocked");final Set<Integer> fangIds=new HashSet<>();int warnFx,ringFx,maxMulti;
 void register(PersonalWaveReviewServer.Peer q){q.p.connection.handleCustomPayload(new ServerboundCustomPayloadPacket(new RegistrationPayload(RegistrationPayload.REGISTER,List.of(Protocol.State.ID.id(),Protocol.Fx.ID.id(),GuardianGeyserFrame.TYPE.id(),ArenaFrame.ID.id(),SealTentacleStrikeFrame.TYPE.id(),SealSceneFrame.ID.id(),OverloadSceneFrame.ID.id(),me.copimine.fabric.hud.GuardianHudFrame.ID.id()))));}
 void ok(boolean b,String why){if(!b)throw new AssertionError(why);}
 public void onInitializeServer(){ok(Files.exists(Path.of("loopback-fixture.marker")),"isolated only");ServerTickEvents.END_SERVER_TICK.register(this::tick);}
 void tick(MinecraftServer s){int now=s.getTickCount();if(done||now<25)return;try{
 if(step==0){f.build(s);step++;at=now;return;}
 if(step==1&&now-at>24){for(int i=0;i<Integer.getInteger("copimine.test.wave2.members",1);i++){var p=f.connect(s,"SealTester"+i,new Vec3(i*2+.5,63,4.0));f.kit(p.p);register(p);pp.add(p);}step++;at=now;return;}
 for(var q:pp){FixturePeer.respond(q.p,q.c,false);f.drain(q);q.p.doTick();ok(q.p.isAlive(),"fixture died");q.p.setHealth(q.p.getMaxHealth());q.p.getFoodData().setFoodLevel(20);q.geysers.clear();q.strikes.clear();for(var fx:q.siegeCues){if(fx.label().equals("guardian_seal_ring_lane"))warnFx++;if(fx.label().equals("guardian_ring_wave"))ringFx++;}q.siegeCues.clear();q.bossStates.clear();q.guardianHuds.clear();q.pairedBossStates.clear();}
 if(step==2&&now-at>=75){ok(r.boss(pp.getFirst().p,trans?3:4)==1,"practice IV");s.getCommands().performPrefixedCommand(s.createCommandSourceStack(),"tick rate 115");step++;at=now;return;}if(step!=3)return;
 var g=r.bossMob();if(g==null||!r.bossVulnerable(g)){ok(now-at<2500,"missing native boss IV: "+r.statusLine());return;}if(trans&&!pushed&&g.phase()==2){g.setHealth((float)(g.getMaxHealth()*.19));pushed=true;at=now;System.out.println("BOSS_QA_PHASE_TRANSITION_TRIGGER III -> IV generation="+r.bossGeneration());return;}ok(g.phase()==3,"phase: "+g.phase());if(begin<0){begin=now;if(blocked){var a=r.bossArena();for(int x=-26;x<=26;x++)for(int z=-26;z<=26;z++){double h=Math.hypot(x,z);if(h>=18&&h<=22)for(int y=59;y<=67;y++)f.w.setBlock(new net.minecraft.core.BlockPos(x,y,z),net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(),2);}}System.out.println("BOSS_QA_ENTRY phase="+g.phase()+" roster="+r.bossPlayers().size()+" arena="+r.bossArena()+" pos="+g.position());ok(r.bossPlayers().size()==pp.size(),"roster");}
 var c=RaidHands.controller();int age=now-begin;var a=r.bossArena();
 for(var fang:f.w.getEntitiesOfClass(net.minecraft.world.entity.projectile.EvokerFangs.class,g.getBoundingBox().inflate(a.radius()*2)))fangIds.add(fang.getId());if(c.cast!=null&&CompactHands.grip!=null)throw new AssertionError("overlapping ring/grip");
 var raid=RaidHands.groups.get(c);if(raid!=null)maxMulti=Math.max(maxMulti,raid.size());Object cur=c.cast!=null?c.cast:CompactHands.grip;if(cur!=previous){if(previous!=null && age-lastStart<2)oneTick++;warned=false;lastStart=age;
 if(cur==null){lastEnd=age;prevWave=0;}else{var cast=(LastSealController.Cast)cur;casts++;whom.add(cast.target);if(cast.family==LastSealController.Family.RING_WAVES)rings++;else if(cur==CompactHands.grip)hand++;else grabs++;
 System.out.println("BOSS_QA_CAST t="+age+" id="+cast.family+" compact="+(cur==CompactHands.grip)+" warn="+cast.warn+" active="+cast.active+" target="+cast.target+" gap="+(age-lastEnd));}
 previous=cur;}
 if(cur!=null&&!warned){var x=(LastSealController.Cast)cur;if(r.bossTick()-x.start>=x.warn){warned=true;resolved++;if(x.family==LastSealController.Family.RING_WAVES){ringResolved++;if(firstRing<0)firstRing=age;}else if(cur==CompactHands.grip)handResolved++;else grabsResolved++;}}
 if(c.cast!=null&&c.cast.family==LastSealController.Family.RING_WAVES&&c.cast.wave>prevWave){prevWave=c.cast.wave;passes++;}
 if(age%40==0){int i=0;for(var q:pp){if(q.p.isPassenger()||CompactHands.grip!=null){i++;continue;}double radius=2.8+i*.55;double ang=(i+.1)*2*Math.PI/pp.size();double x=g.getX()+radius*Math.cos(ang),z=g.getZ()+radius*Math.sin(ang);if(a.distanceSqr(x,z)>Math.pow(a.radius()-2,2)){x=a.x()+radius*Math.cos(ang);z=a.z()+radius*Math.sin(ang);}double y=r.bossHazardFloor(x,z,a.y());if(Double.isFinite(y))q.p.connection.teleport(x,y,z,0,0);i++;}}
 if(age>=(blocked?500:2400)){System.out.println("BOSS_QA_CADENCE ticks="+age+" casts="+casts+" compact="+hand+" grabs="+grabs+" rings="+rings+" passes="+passes+" targets="+whom.size()+" resolved="+resolved+" phantom="+oneTick+" firstRing="+firstRing+" resolvedHands="+handResolved+" resolvedGrabs="+grabsResolved+" resolvedRings="+ringResolved+" warnPackets="+warnFx+" wavePackets="+ringFx+" EvokerFangs="+fangIds.size()+" maxSimultaneousGrabTargets="+maxMulti);ok(casts>0&&fangIds.isEmpty(),"casts/fangs");if(blocked){ok(rings==0&&passes==0&&ringFx==0,"unsafe ring");}else if(Boolean.getBoolean("r139.new")){ok(whom.size()==pp.size()&&oneTick==0&&firstRing>=30&&firstRing<180&&passes>=6&&warnFx>=pp.size()&&ringFx>=6*pp.size(),"IV invariants");}done=true;System.out.println("BOSS_QA_PASS");s.halt(false);}
 }catch(Throwable x){x.printStackTrace();System.out.println("BOSS_QA_CASE_FAIL "+x);done=true;s.halt(false);}}}

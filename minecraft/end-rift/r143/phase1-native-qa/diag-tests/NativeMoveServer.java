package me.copimine.fabric.event;
import java.nio.file.*;import java.util.*;
import me.copimine.fabric.RiftMobs;
import me.copimine.fabric.anticheat.*;
import me.copimine.fabric.auth.AuthModule;
import me.copimine.endevent.domain.EventPhase;
import ac.grim.grimac.GrimAPI;
import ac.grim.grimac.player.GrimPlayer;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.item.*;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.phys.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.GameType;
import net.minecraft.network.protocol.game.ClientboundSetHeldSlotPacket;

/** Synthetic signed, non-op Survival real-client P1 ray contact. Never changes Grim checks or boss cast logic. */
public final class NativeMoveServer implements DedicatedServerModInitializer {
 final RiftService r=RiftService.get(); final Path action=Path.of("qa-action");
 ServerLevel w;ServerPlayer p;RiftMobs.Guardian boss;Vec3 seat,last;
 int stage,at,registerAt=-1000,gone,warning,live,side,shield,grimShield,lease,hull,anchorMirror,move,hits,tail;
 boolean finished,anchoredReleased;double peakVl,initialVl,maxMove;long rayStart=-1;
 String lastAction="";
 static void req(boolean b,String m){if(!b)throw new AssertionError(m);}
 public void onInitializeServer(){req(Files.exists(Path.of("loopback-fixture.marker"))&&Boolean.getBoolean("copimine.test.r137"),"lab only");ServerTickEvents.END_SERVER_TICK.register(this::tick);net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.AFTER_DAMAGE.register((life,d,base,taken,blocked)->{if(life==p&&taken>0&&!blocked)hits++;});}
 void command(String cmd)throws Exception{if(!cmd.equals(lastAction)){Files.writeString(action,cmd);lastAction=cmd;System.out.println("R137_ACTION "+cmd);}}
 void tp(double x,double y,double z,float yaw){p.connection.teleport(x,y,z,yaw,0);}
 void equip(){p.setGameMode(GameType.SURVIVAL);p.getInventory().setItem(1,new ItemStack(Items.SHIELD));p.getInventory().setItem(2,new ItemStack(Items.COOKED_BEEF,64));for(int slot=3;slot<=5;slot++)p.getInventory().setItem(slot,new ItemStack(Items.SHIELD));p.getInventory().setSelectedSlot(1);p.connection.send(new ClientboundSetHeldSlotPacket(1));for(var e:Map.of(EquipmentSlot.HEAD,Items.NETHERITE_HELMET,EquipmentSlot.CHEST,Items.NETHERITE_CHESTPLATE,EquipmentSlot.LEGS,Items.NETHERITE_LEGGINGS,EquipmentSlot.FEET,Items.NETHERITE_BOOTS).entrySet())p.setItemSlot(e.getKey(),new ItemStack(e.getValue()));p.inventoryMenu.broadcastChanges();}
 void tick(MinecraftServer s){if(finished||s.getTickCount()<25)return;try{
  int now=s.getTickCount();
  if(stage==0){req(s.getLocalIp().equals("127.0.0.1"),"not loopback");w=s.overworld();w.getGameRules().set(net.minecraft.world.level.gamerules.GameRules.SPAWN_MOBS,false,s);
   for(int a=-3;a<=2;a++)for(int b=-3;b<=2;b++){w.setChunkForced(a,b,true);w.getChunk(a,b);}
   for(int x=-28;x<=28;x++)for(int z=-28;z<=28;z++){w.setBlock(new BlockPos(x,62,z),Blocks.DEEPSLATE_TILES.defaultBlockState(),Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE);for(int y=63;y<=84;y++)if(Math.abs(x)==28||Math.abs(z)==28||y==84)w.setBlock(new BlockPos(x,y,z),Blocks.DEEPSLATE_BRICKS.defaultBlockState(),Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE);}
   req(r.setArenaAt(s,.5,63,.5,26)==1,"arena set failed");w.setBlock(r.arena().core(),Blocks.LODESTONE.defaultBlockState(),Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE);command("wait");stage=1;at=now;return;}
  if(stage==1){p=s.getPlayerList().getPlayerByName("labplayer");if(p==null)return;if(!AuthModule.isAuthenticated(p)){if(now-registerAt>80){var pw=UUID.randomUUID().toString().replace("-","").substring(0,20);s.getCommands().performPrefixedCommand(p.createCommandSourceStack(),"register "+pw+" "+pw);registerAt=now;}return;}if(!ServerAntiCheat.admitted(true,p))return;
   var g=GrimAPI.INSTANCE.getPlayerDataManager().getPlayer(p.getUUID());if(g==null)return;
   req(p.gameMode()==GameType.SURVIVAL&&!s.getPlayerList().isOp(new net.minecraft.server.players.NameAndId(p.getGameProfile())),"fixture must be non-op survival");equip();tp(8.5,63,.5,90);System.out.println("R137_SIGNED_REAL_CLIENT_READY player="+p.getGameProfile().name()+" grim=true attested=true");stage=2;at=now;return;}
  if(p==null||p.hasDisconnected()||s.getPlayerList().getPlayer(p.getUUID())==null){req(++gone<10,"signed player unexpectedly disconnected action="+lastAction+" peakNoSlow="+peakVl);return;}gone=0;
  GrimPlayer g=GrimAPI.INSTANCE.getPlayerDataManager().getPlayer(p.getUUID());if(g==null)return;
  if(now%10==0){p.setHealth(p.getMaxHealth());p.getFoodData().setFoodLevel(20);} // fixture only, no invulnerability or motion modifications.
  req(p.gameMode()==GameType.SURVIVAL,"unexpected mode change");
  if(stage==2){if(now-at<50)return;req(r.boss(p,1)==1,"P1 boss did not start");stage=3;at=now;command("wait");return;}
  if(stage==3){var m=r.bossMob();if(m==null||!r.bossVulnerable(m)||!PrismAnchor.held(m)||FirstSealBeam.start<0){req(now-at<2200,"natural P1 prism never started "+r.statusLine());return;}
   boss=m;seat=m.position();rayStart=FirstSealBeam.start;req(m.phase()==0&&m.cast()==1&&r.bossParticipant(p)&&!m.isPushable()&&r.phase()==EventPhase.BOSS_ACTIVE,"not genuine anchored ray");
   // One legal, non-overlapping setup teleport to the outer side of the real native AABB. Thereafter all motion is ordinary client buttons.
   var b=m.getBoundingBox();double gap=.27,x=b.maxX+p.getBbWidth()*.5+gap,y=m.getY()+.012,z=m.getZ();AABB playerBox=p.getBoundingBox().move(new Vec3(x-p.getX(),y-p.getY(),z-p.getZ()));req(!playerBox.intersects(b)&&w.noBlockCollision(p,playerBox),"unsafe fixture side seat");tp(x,y,z,90);command("wait");initialVl=g.checkManager.getNoSlow().getViolations();last=p.position();stage=4;at=now;System.out.println("R139_BEGIN epoch="+System.currentTimeMillis()+" scene=BOSS_I_ANCHOR start="+rayStart+" seat="+seat+" hull="+b+" legalGap="+gap);return;}
  if(stage==4){long age=r.bossTick()-rayStart;req(boss==r.bossMob()&&boss.isAlive(),"boss disappeared during anchored ray");
   if(PrismAnchor.held(boss)){req(boss.phase()==0&&boss.cast()==1&&!boss.isPushable()&&boss.position().distanceToSqr(seat)<1e-8,"prism drift or wrong cast");req(GuardianHull.solid(boss,p),"authoritative ordinary hull disappeared");if(age<40)warning++;else live++;
    int a=(int)age;command(a<12?"wait":a<125?"shield-forward":a<150?"shield-back":a<240?"shield-forward":a<265?"walk-back":a<360?"shield-forward":a<390?"shield-left":"shield-forward");
    // Observe actual server physics and transaction-confirmed Grim mirror, never inject a fixture lease or velocity.
    if(p.isUsingItem())shield++;if(g.packetStateData.isSlowedByUsingItem())grimShield++;var h=GuardianHardHull.collider(g);if(GuardianHardHull.lease(g).activeId(g.worldName,GuardianHardHull.eligible(g))==boss.getId())lease++;if(h!=null)hull++;
    var packet=g.compensatedEntities.getEntity(boss.getId());if(packet!=null&&GuardianPacketState.isGuardian(packet)){var st=GuardianPacketState.read(packet);if(st!=null&&st.valid()&&st.role()==8&&st.generation()==r.bossGeneration()&&st.phase()==0&&st.cast()==1)anchorMirror++;}
    var b=boss.getBoundingBox();var pb=p.getBoundingBox();if(Math.abs(pb.minX-b.maxX)<.10&&pb.maxY>b.minY&&pb.minY<b.maxY&&pb.maxZ>b.minZ&&pb.minZ<b.maxZ&&p.isUsingItem())side++;
    if(age%20==0)System.out.println("QA_P1_NATIVE age="+age+" shield="+p.isUsingItem()+" grimShield="+g.packetStateData.isSlowedByUsingItem()+" nativeSide="+side+" bodyLease="+lease+" definiteHull="+hull+" mirrorAnchor="+anchorMirror+" nativePosition="+p.position()+" box="+b+" shieldItem="+p.getMainHandItem()+" NoSlow="+g.checkManager.getNoSlow().getViolations());
   }else{req(age>=435,"anchor ended early "+age);anchoredReleased=true;command(tail%60<30?"shield-back":"shield-forward");tail++;}
   double d=p.position().distanceTo(last);last=p.position();if(d>.007)move++;maxMove=Math.max(maxMove,d);peakVl=Math.max(peakVl,g.checkManager.getNoSlow().getViolations());
   if(tail>=Integer.getInteger("qa.i.tail",100)){req(anchoredReleased&&warning>=24&&live>=390&&side>=12&&shield>=200&&grimShield>=190&&lease>=350&&hull>=250&&anchorMirror>=350&&move>=20&&peakVl<35,"insufficient real contact/lease/ray or excessive NoSlow warning="+warning+" live="+live+" side="+side+" shield="+shield+" grimShield="+grimShield+" lease="+lease+" hull="+hull+" mirror="+anchorMirror+" moves="+move+" peak="+peakVl);
    System.out.println("QA_P1_SERVER_PASS warning="+warning+" live="+live+" anchoredReleased=true sideShield="+side+" nativeShield="+shield+" grimShield="+grimShield+" transactionLease="+lease+" definiteHull="+hull+" anchorMetadata="+anchorMirror+" realMovement="+move+" hits="+hits+" initialNoSlow="+initialVl+" peakNoSlow="+peakVl+" finalNoSlow="+g.checkManager.getNoSlow().getViolations()+" maxMove="+maxMove);
    command("wait");req(r.stop(p)==1,"P1 scope teardown");finish(s,true);return;}
   req(now-at<800,"ray/tail fixture timed out");return;}
 }catch(Throwable e){e.printStackTrace();finish(s,false);}}
 void finish(MinecraftServer s,boolean pass){finished=true;System.out.println("R137_NATIVE_MOVE_"+(pass?"DONE":"FAIL"));s.halt(false);}
}

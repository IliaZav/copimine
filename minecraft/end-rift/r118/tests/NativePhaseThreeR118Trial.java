package me.copimine.fabric.event;

import java.util.*;import net.fabricmc.fabric.impl.networking.RegistrationPayload;import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;import java.nio.file.*;import java.lang.reflect.*;
import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.ReferenceCountUtil;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.*;
import me.copimine.fabric.RiftMobs;
import me.copimine.fabric.SealSceneTimeline;
import me.copimine.fabric.admin.AdminHubServer;
import me.copimine.fabric.anticheat.ServerCheatGuard;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.Connection;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import me.copimine.fabric.RiftMobs;import net.fabricmc.api.DedicatedServerModInitializer;import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;import net.minecraft.core.BlockPos;import net.minecraft.core.Direction;import net.minecraft.core.registries.Registries;import net.minecraft.network.protocol.game.*;import net.minecraft.server.MinecraftServer;import net.minecraft.server.level.ServerLevel;import net.minecraft.server.level.ServerPlayer;import net.minecraft.world.InteractionHand;import net.minecraft.world.item.*;import net.minecraft.world.item.enchantment.Enchantments;import net.minecraft.world.entity.*;import net.minecraft.world.entity.projectile.arrow.AbstractArrow;import net.minecraft.world.phys.*;import net.minecraft.world.level.GameType;

/** Disposable native phase-III test. No hit/HP override: protocol movement, vanilla equipment and real attacks. */
public final class NativePhaseThreeR118Trial implements DedicatedServerModInitializer{
 final PersonalWaveReviewServer fixture=new PersonalWaveReviewServer();final RiftService r=RiftService.get(); final int members=Integer.getInteger("copimine.test.wave2.members",1),Y=72; final boolean weapons=Boolean.getBoolean("copimine.qa.boss.weapons");final List<PersonalWaveReviewServer.Peer> peers=new ArrayList<>();final Map<UUID,Integer> received=new HashMap<>(),sent=new HashMap<>();final Map<Integer,Integer> casts=new TreeMap<>(),contacts=new TreeMap<>();final Map<String,Integer> damageSources=new TreeMap<>();final Set<String> weaponHits=new TreeSet<>();final Set<UUID> castTargets=new HashSet<>();final Map<UUID,String> arrows=new HashMap<>();final Map<UUID,Long> lastHit=new HashMap<>();ServerLevel w;boolean built,started,done,shot,guestChecked,maceArmed;int ready,begin,stage,stageAt,seq,fallMoves,lastCast,lastStart,transitionAt=-1;float initialHp,finalHp;double scale,fallDY;UUID boss;int damageEvents,totalHits,badYaw,nearPhysical,ordinaryWind,directMeleeContacts,floorContacts,indirectContacts,whipContacts,plateContacts,jetContacts; final Map<Integer,Set<Integer>> geyserStates=new TreeMap<>(); final Map<Integer,Integer> geyserKinds=new TreeMap<>(), geyserCells=new TreeMap<>(), geyserHits=new TreeMap<>(); final Map<UUID,Integer> ventCursor=new HashMap<>(); int geyserActiveId=-1,geyserActiveKind=-1;Field director;GuardianDirector.Cast prior;long wallStart;
 static void ok(boolean b,String why){if(!b)throw new AssertionError(why);}static void out(String fmt,Object...args){System.out.printf(Locale.ROOT,"BOSS_III_NATIVE "+fmt+"%n",args);}
 static String classifyDamageSource(){
  return StackWalker.getInstance().walk(stream->{
   for(var frame:stream.toList()){
    String cls=frame.getClassName(),meth=frame.getMethodName();
    if(cls.endsWith(".InfernoController")&&meth.equals("floorContact"))return "floor";
    if(cls.endsWith(".InfernoController")&&meth.equals("rareContact"))return "floor_rare";
    if(cls.endsWith(".ForgeChains")&&meth.equals("lash"))return "whip";
    if(cls.endsWith(".ForgeChains")&&meth.equals("plume"))return "jet";
    if(cls.endsWith(".KilnPlate"))return "plate";
    if(cls.endsWith(".CalderaDuel"))return "meteor";
    if(cls.endsWith(".GuardianGeyserController"))return "geyser";
    if(cls.endsWith(".GuardianStrikes")&&meth.equals("fissure"))return "fissure";
    if(cls.endsWith(".GuardianStrikes")&&meth.equals("resolve"))return "melee";
   }
   return "indirect";
  });
 }
 public void onInitializeServer(){ok(Files.exists(Path.of("loopback-fixture.marker")),"disposable loopback only");try{director=RiftService.class.getDeclaredField("director");director.setAccessible(true);}catch(Exception e){throw new RuntimeException(e);}ServerTickEvents.END_SERVER_TICK.register(this::tick);ServerLivingEntityEvents.AFTER_DAMAGE.register((life,d,base,taken,blocked)->{if(!started||done||blocked||taken<=0)return;var g=r.bossMob();if(g==null)return;if(life==g&&d.getEntity() instanceof ServerPlayer p&&peers.stream().anyMatch(x->x.p==p)){totalHits++;sent.merge(p.getUUID(),1,Integer::sum);String type=d.getDirectEntity() instanceof AbstractArrow ar?arrows.getOrDefault(ar.getUUID(),"arrow"):p.getMainHandItem().is(Items.MACE)&&d.getMsgId().toLowerCase(Locale.ROOT).contains("mace")?"mace":p.getMainHandItem().is(Items.IRON_SWORD)||p.getMainHandItem().is(Items.NETHERITE_SWORD)?"sword":"other";if(weaponHits.add(type))out("WEAPON_HIT tool=%s damage=%s actual=%.4f physicalHp=%.5f",type,d.getMsgId(),taken,g.getHealth());}
 else if(life instanceof ServerPlayer p&&peers.stream().anyMatch(x->x.p==p)&&d.getEntity()==g){damageEvents++;received.merge(p.getUUID(),1,Integer::sum);int id=g.cast();contacts.merge(id,1,Integer::sum);if(id==13&&geyserActiveKind>=0)geyserHits.merge(geyserActiveKind,1,Integer::sum);String src=classifyDamageSource();damageSources.merge(src,1,Integer::sum);switch(src){case "melee"->directMeleeContacts++;case "whip"->whipContacts++;case "plate"->plateContacts++;case "jet"->{jetContacts++; for(var ring:ForgeChains.splashRing)if(ring!=null&&ring.isAlive()){
 var v=p.position().subtract(ring.position());
 if(v.horizontalDistanceSqr()<=2.9*2.9&&Math.abs(v.y)<=1.2){poolContacts++;out("SPLASH_POOL_DAMAGE distance=%.2f taken=%.3f",v.horizontalDistance(),taken);}
 }}case "floor","floor_rare"->floorContacts++;default->indirectContacts++;}double a=Math.toDegrees(Math.atan2(-(p.getX()-g.getX()),p.getZ()-g.getZ()));double err=Math.abs(Math.IEEEremainder(a-g.getYRot(),360));if(id>=8&&id<=11){if("melee".equals(src)){nearPhysical++;double baseArc=switch(id){case 8->.96;case 9->1.9;case 10->.53;default->1.25;};GuardianDirector.Cast liveCast=null;try{var gd=(GuardianDirector)director.get(r);if(gd!=null)liveCast=gd.active();}catch(Exception ignored){}double allowed=Math.toDegrees(liveCast!=null&&liveCast.skill().id==id?GuardianCadence.arc(baseArc,g,liveCast):baseArc);if(err>allowed+8)badYaw++;out("PHYSICAL_CONTACT source=melee cast=%d age=%.2f yaw=%.1f body=%.1f head=%.1f angleError=%.1f allowed=%.1f range=%.2f hp=%.2f",id,g.castAge(0),g.getYRot(),g.yBodyRot,g.getYHeadRot(),err,allowed,p.distanceTo(g),p.getHealth());}else{out("INDIRECT_CONTACT source=%s cast=%d age=%.2f angleError=%.1f range=%.2f hp=%.2f",src,id,g.castAge(0),err,p.distanceTo(g),p.getHealth());}}}});}
    private PersonalWaveReviewServer.Peer connect(MinecraftServer s, ServerLevel w, String name, boolean op, double x, double y, double z, int slot) {
        UUID uid = UUID.nameUUIDFromBytes(("P4R112:" + name).getBytes(StandardCharsets.UTF_8));
        var profile = new GameProfile(uid, name);
        var cookie = CommonListenerCookie.createInitial(profile, false);
        var p = new ServerPlayer(s, w, profile, cookie.clientInformation());
        var conn = new Connection(PacketFlow.SERVERBOUND);
        var ch = new EmbeddedChannel(conn);
        try {
            var f = Connection.class.getDeclaredField("address");
            f.setAccessible(true);
            f.set(conn, new InetSocketAddress("127.0.0.1", 43000 + slot * 19));
        } catch (Throwable ignored) {}
        s.getPlayerList().placeNewPlayer(conn, p, cookie);
        p.setPos(x, y, z);
        p.setOnGround(true);
        p.setGameMode(GameType.SURVIVAL);
        if (op) s.getPlayerList().op(p.nameAndId());
        try { me.copimine.fabric.anticheat.FixturePeer.join(p, ch); } catch (Exception e) { throw new AssertionError(e); }
        p.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
        return new PersonalWaveReviewServer.Peer(p,ch);
    }

 void build(MinecraftServer s)throws Exception{fixture.build(s);FurnaceFixture.install(fixture,s);w=fixture.w;for(int i=0;i<members;i++){double a=i*Math.PI*2/members;var q=connect(s,w,"BossLab"+i,i==0,Math.sin(a)*9+.5,Y,Math.cos(a)*9+.5,i);fixture.kit(q.p);q.p.getInventory().setItem(1,new ItemStack(Items.GOLDEN_APPLE,64));q.p.getInventory().setItem(2,new ItemStack(Items.COOKED_BEEF,64));q.p.getInventory().setItem(3,new ItemStack(Items.BOW));q.p.getInventory().setItem(4,new ItemStack(Items.CROSSBOW));q.p.getInventory().setItem(5,new ItemStack(Items.MACE));q.p.getInventory().setItem(6,new ItemStack(Items.ARROW,64));q.p.connection.handleCustomPayload(new ServerboundCustomPayloadPacket(new RegistrationPayload(RegistrationPayload.REGISTER,List.of(me.copimine.fabric.Protocol.State.ID.id(),me.copimine.fabric.hud.GuardianHudFrame.ID.id(),me.copimine.fabric.GuardianGeyserFrame.TYPE.id(),me.copimine.fabric.OverloadSceneFrame.ID.id(),me.copimine.fabric.InfernoFrame.ID.id()))));fixture.drain(q);peers.add(q);}ready=s.getTickCount();built=true;}
 float[] look(Vec3 eyes,Vec3 target){var d=target.subtract(eyes);return new float[]{(float)Math.toDegrees(Math.atan2(-d.x,d.z)),(float)-Math.toDegrees(Math.atan2(d.y,Math.hypot(d.x,d.z)))};}
 Vec3 aim(RiftMobs.Guardian g){return g.position().add(0,Math.min(1.48,g.getBbHeight()*.6),0);}
 Vec3 seat(ServerPlayer p,RiftMobs.Guardian g,double dist,double height){for(int i=0;i<24;i++){double a=(i*2*Math.PI/24)+.1;var at=new Vec3(g.getX()+Math.cos(a)*dist,Y+height,g.getZ()+Math.sin(a)*dist);if(r.arena().distanceSqr(at.x,at.z)>22*22)continue;if(!w.noBlockCollision(p,new AABB(at.x-.3,at.y+.03,at.z-.3,at.x+.3,at.y+1.79,at.z+.3)))continue;return at;}return null;}
 void diagnosticSeat(PersonalWaveReviewServer.Peer q,RiftMobs.Guardian g,Vec3 at,boolean ground){var p=q.p;var rot=look(at.add(0,p.getEyeHeight(),0),aim(g));p.connection.teleport(at.x,at.y,at.z,rot[0],rot[1]);fixture.drain(q);p.setOnGround(ground);p.setDeltaMovement(Vec3.ZERO);p.connection.resetPosition();out("DIAGNOSTIC_POSITION player=%s dist=%.2f height=%.2f",p.getGameProfile().name(),p.distanceTo(g),at.y-Y);}
 void move(PersonalWaveReviewServer.Peer q,RiftMobs.Guardian g,double wanted,double speed){var p=q.p;Vec3 pos=p.position(),dd=g.position().subtract(pos);double d=Math.hypot(dd.x,dd.z);var next=pos;if(d>.001){double step=Math.clamp(d-wanted,-speed,speed);var v=new Vec3(dd.x/d*step,0,dd.z/d*step);if(r.arena().distanceSqr(pos.x+v.x,pos.z+v.z)<25*25&&w.noBlockCollision(p,p.getBoundingBox().move(v)))next=pos.add(v);}if(r.arena().distanceSqr(pos.x,pos.z)>24.8*24.8){var center=new Vec3(.5-pos.x,0,.5-pos.z).normalize().scale(speed);if(w.noBlockCollision(p,p.getBoundingBox().move(center)))next=pos.add(center);}var foot=BlockPos.containing(next.x,next.y-.12,next.z);if(w.getBlockState(foot).is(net.minecraft.world.level.block.Blocks.MAGMA_BLOCK)){
 Vec3 best=null;double score=-999;for(int j=0;j<20;j++){double a=j*Math.PI/10,dx=Math.cos(a),dz=Math.sin(a);Vec3 step=new Vec3(dx*speed,0,dz*speed),far=pos.add(dx*1.98,0,dz*1.98);if(r.arena().distanceSqr(far.x,far.z)>=24.5*24.5||!w.noBlockCollision(p,p.getBoundingBox().move(step))||w.getBlockState(BlockPos.containing(far.x,far.y-.12,far.z)).is(net.minecraft.world.level.block.Blocks.MAGMA_BLOCK))continue;double value=(dx*dd.x+dz*dd.z)/Math.max(1,d)*(d>wanted?1:-1);if(value>score){score=value;best=pos.add(step);}}if(best!=null)next=best;}
 var rot=look(next.add(0,p.getEyeHeight(),0),aim(g));p.connection.resetPosition();p.connection.handleMovePlayer(new ServerboundMovePlayerPacket.PosRot(next,rot[0],rot[1],true,false));p.connection.handleClientTickEnd(ServerboundClientTickEndPacket.INSTANCE);}
 void select(ServerPlayer p,int slot){if(p.getInventory().getSelectedSlot()!=slot){p.getInventory().setSelectedSlot(slot);p.connection.send(new ClientboundSetHeldSlotPacket(slot));}}
 boolean needFood(ServerPlayer p){if(p.isUsingItem()&&p.getMainHandItem().is(Items.BOW)&&p.getHealth()<14)p.releaseUsingItem();if(p.isUsingItem())return true;if(p.getHealth()<14&&p.getInventory().getItem(1).getCount()>0){select(p,1);p.startUsingItem(InteractionHand.MAIN_HAND);return true;}if(p.getFoodData().getFoodLevel()<14&&p.getInventory().getItem(2).getCount()>0){select(p,2);p.startUsingItem(InteractionHand.MAIN_HAND);return true;}return false;}
 void fireRecord(ServerPlayer p,String type){for(var e:w.getEntities((Entity)null,new AABB(p.position().subtract(6,6,6),p.position().add(6,6,6)),a->a instanceof AbstractArrow ar&&ar.getOwner()==p))arrows.putIfAbsent(e.getUUID(),type);}
 void enter(int n,int tick){stage=n;stageAt=tick;shot=false;}
 void diagnostic(PersonalWaveReviewServer.Peer q,RiftMobs.Guardian g,int now){var p=q.p;int elapsed=now-stageAt;ok(now-begin<1800,"weapon diagnostic timed out stage="+stage+" hits="+weaponHits);if((stage==0||stage==1||stage==5)&&needFood(p))return;
  if(stage==0){if(now-begin<110||p.getAttackStrengthScale(0)<.99f)return;var at=seat(p,g,2.4,0);if(at==null)return;diagnosticSeat(q,g,at,true);p.getInventory().setItem(7,new ItemStack(Items.IRON_SWORD));select(p,7);enter(1,now);return;}
  if(stage==1){select(p,7);move(q,g,2.35,.20);if(p.distanceTo(g)<3&&p.hasLineOfSight(g)&&p.getAttackStrengthScale(.5f)>=.92f)p.connection.handleAttack(new ServerboundAttackPacket(g.getId()));if(weaponHits.contains("sword")){var at=seat(p,g,10,0);if(at==null)return;diagnosticSeat(q,g,at,true);select(p,3);enter(2,now);}return;}
  if(stage==2){move(q,g,9.5,.20);if(!shot&&!p.isUsingItem()){p.connection.handleUseItem(new ServerboundUseItemPacket(InteractionHand.MAIN_HAND,++seq,p.getYRot(),p.getXRot()));shot=true;stageAt=now;return;}if(shot&&elapsed>=25&&p.isUsingItem()){p.connection.handlePlayerAction(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.RELEASE_USE_ITEM,BlockPos.ZERO,Direction.DOWN,++seq));fireRecord(p,"bow");stageAt=now;}if(weaponHits.contains("bow")){select(p,4);enter(3,now);}else if(!p.isUsingItem()&&now-stageAt>45){shot=false;}return;}
  if(stage==3){move(q,g,10,.20);if(!CrossbowItem.isCharged(p.getMainHandItem())){if(!p.isUsingItem()){p.connection.handleUseItem(new ServerboundUseItemPacket(InteractionHand.MAIN_HAND,++seq,p.getYRot(),p.getXRot()));stageAt=now;}else if(elapsed>=28){p.connection.handlePlayerAction(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.RELEASE_USE_ITEM,BlockPos.ZERO,Direction.DOWN,++seq));}return;}enter(4,now);return;}
  if(stage==4){move(q,g,9.5,.18);if(!shot){p.connection.handleUseItem(new ServerboundUseItemPacket(InteractionHand.MAIN_HAND,++seq,p.getYRot(),p.getXRot()));fireRecord(p,"crossbow");shot=true;stageAt=now;}if(weaponHits.contains("crossbow")){select(p,5);enter(5,now);}else if(now-stageAt>45)enter(3,now);return;}
  if(stage==5){if(elapsed<35||p.getAttackStrengthScale(0)<.99f||Math.abs(g.getY()-Y)>1)return;var at=seat(p,g,2.1,7.1);if(at==null)return;diagnosticSeat(q,g,at,false);fallDY=0;select(p,5);enter(6,now);return;}
  if(stage==6){fallDY=(fallDY-.08)*.98;double y=p.getY()+fallDY;var dir=g.position().subtract(p.position());double d=Math.hypot(dir.x,dir.z);double factor=d>2.25?Math.min(.18,d-2.25)/d:d<1.6?-Math.min(.12,1.6-d)/Math.max(.01,d):0;Vec3 at=new Vec3(p.getX()+dir.x*factor,y,p.getZ()+dir.z*factor);var rot=look(at.add(0,p.getEyeHeight(),0),aim(g));p.connection.handleMovePlayer(new ServerboundMovePlayerPacket.PosRot(at,rot[0],rot[1],false,false));p.connection.handleClientTickEnd(ServerboundClientTickEndPacket.INSTANCE);fallMoves++;if(p.distanceTo(g)<3.8&&y<=g.getY()+2.1&&MaceItem.canSmashAttack(p)&&p.hasLineOfSight(g)){out("MACE_NATIVE_FALL serverFall=%.3f packetMoves=%d",p.fallDistance,fallMoves);p.connection.handleAttack(new ServerboundAttackPacket(g.getId()));if(weaponHits.contains("mace")){select(p,0);enter(7,now);return;}}if(y<=Y+.03){enter(5,now);return;}}
 }
 void combat(PersonalWaveReviewServer.Peer q,RiftMobs.Guardian g,int i,int now){var p=q.p;ok(p.isAlive(),"native participant died during phase III "+p.getGameProfile().name()+" health="+p.getHealth());boolean ranged=(members==1?(now-begin)%760<170:i==members-1||i==members-2);if(needFood(p)&&!p.getMainHandItem().is(Items.BOW)){move(q,g,7,.21);return;}if(ranged&&p.getInventory().countItem(Items.ARROW)>0){select(p,3);move(q,g,10,.21);long start=lastHit.getOrDefault(p.getUUID(),-1L);if(!p.isUsingItem()){p.connection.handleUseItem(new ServerboundUseItemPacket(InteractionHand.MAIN_HAND,++seq,p.getYRot(),p.getXRot()));lastHit.put(p.getUUID(),(long)now);}else if(now-start>=25){p.connection.handlePlayerAction(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.RELEASE_USE_ITEM,BlockPos.ZERO,Direction.DOWN,++seq));fireRecord(p,"bow");}return;}if(p.isUsingItem())p.stopUsingItem();select(p,0);move(q,g,2.65,.23);if(p.distanceTo(g)<3.15&&p.hasLineOfSight(g)&&p.getAttackStrengthScale(.5f)>=.9f)p.connection.handleAttack(new ServerboundAttackPacket(g.getId()));}
 final String cold=System.getProperty("copimine.test.wave2.cold","");long storedRemaining=-1;boolean resetChecked=false;
 int introStart=-1,introEnd=-1,introHitsStart=-1,attempts=0,preIntroPhysical=0,postIntroDamage=0;float hpIntro;final Map<Integer,Set<Integer>> infernoStages=new TreeMap<>();final Set<Long> liveRare=new HashSet<>();final Map<UUID,Integer> sceneCursor=new HashMap<>(),infernoCursor=new HashMap<>();
 boolean meteor,forge,leftVent,rightVent;
 int impactMask,poolContacts;
 boolean expose(PersonalWaveReviewServer.Peer q,RiftMobs.Guardian g,int i){
  if(g.cast()!=30||i>1||members<3)return false;
  int t=(int)g.castAge(0);
  for(int side=0;side<2;side++){
   int local=t-65*side;
   var plate=ForgeChains.plates[side];
   Vec3 spot=null;
   if(i==0&&plateContacts==0&&plate!=null&&plate.torn&&plate.impact<0&&local>=69&&local<=86){
    spot=plate.finish;
   }else if(i==1&&poolContacts==0&&local>=74&&local<102&&ForgeChains.splashRing[side]!=null){
    var ring=ForgeChains.splashRing[side];
    spot=ring.position().add(ForgeChains.normal(ForgeChains.faces[side]).scale(1.37));
   }
   if(spot==null)continue;
   var p=q.p;
   if(p.getHealth()<12){needFood(p);return false;}
   if(!w.noBlockCollision(p,p.getBoundingBox().move(spot.subtract(p.position()))))continue;
   // Position only. Production owns immunity frames, hit detection, LOS and damage.
   if(p.position().distanceToSqr(spot)>.05)diagnosticSeat(q,g,spot,true);
   return true;
  }
  return false;
 }
 void recordSpecials(){
  for(var plate:ForgeChains.plates)if(plate!=null&&plate.impact>=0&&plate.torn&&plate.chips.size()>=8&&plate.root.distanceTo(plate.center)>3)impactMask|=1<<plate.index;
  for(var shot:CalderaDuel.missiles)if(shot!=null&&shot.launched&&shot.hit)meteor=true;
  if(CalderaDuel.boss!=null&&CalderaDuel.enraged(CalderaDuel.boss)&&!CalderaDuel.followers.isEmpty())forge=true;
  if(ForgeChains.ventOpen(0)&&ForgeChains.tongues[0].length>3&&ForgeChains.tongues[0][3]!=null&&ForgeChains.tongues[0][3].isAlive())leftVent=true;
  if(ForgeChains.ventOpen(1)&&ForgeChains.tongues[1].length>3&&ForgeChains.tongues[1][3]!=null&&ForgeChains.tongues[1][3].isAlive())rightVent=true;
 }
 int authCursor=0;boolean authCommandSent; void tick(MinecraftServer s){if(done||s.getTickCount()<25)return;try{
  for(var q:peers){fixture.drain(q);q.p.doTick();}
  if(!built){build(s);return;}int now=s.getTickCount();
  if(!started){if(authCursor<peers.size()){var player=peers.get(authCursor).p; if(!me.copimine.fabric.auth.AuthModule.isAuthenticated(player)){if(!authCommandSent){var pw=System.getenv("CM_TEST_PASSWORD");s.getCommands().performPrefixedCommand(player.createCommandSourceStack(),"register "+pw+" "+pw);authCommandSent=true;}return;}authCursor++;authCommandSent=false;ready=now;return;}if(now-ready<100)return;for(int i=0;i<peers.size();i++){var peer=peers.get(i); var angle=i*Math.PI*2/members;peer.p.connection.teleport(Math.sin(angle)*9+.5,Y,Math.cos(angle)*9+.5,0,0);fixture.drain(peer);}if(cold.equals("resume")){storedRemaining=Long.parseLong(Files.readString(Path.of("cold-owned-mask")).strip());ok(r.state().bossRepelDone,"persisted one-time repel missing");long diskRemaining=r.state().cooldowns.getOrDefault("transition",-1L);ok(Math.abs(diskRemaining-storedRemaining)<=2,"persisted remaining mismatch checkpoint="+storedRemaining+" disk="+diskRemaining);storedRemaining=diskRemaining;ok(r.resume(peers.getFirst().p)==1,"resume command");out("COLD_RESUME_REQUEST remaining=%d repelDone=true",storedRemaining);}else ok(r.boss(peers.getFirst().p,cold.equals("first")?3:2)==1,"phase practice start failed");ok(r.state().roster.size()==members,"roster mismatch");begin=stageAt=now;started=true;wallStart=System.nanoTime();out("START participants=%d naturalIIToIII=true",members);if(!Boolean.getBoolean("copimine.test.wave2.rate20"))s.getCommands().performPrefixedCommand(s.createCommandSourceStack(),"tick rate 60");return;}
  var g=r.bossMob();if(g==null){ok(now-begin<300,"guardian did not spawn");return;}if(boss==null){boss=g.getUUID();initialHp=g.getMaxHealth();scale=g.healthScale;out("GUARDIAN uuid=%s maxPhysicalHp=%.4f scale=%.4f effectiveHp=%.1f initialHp=%.4f",boss,initialHp,scale,initialHp*scale,g.getHealth());}
  for(var q:peers){int i=sceneCursor.getOrDefault(q.p.getUUID(),0);for(;i<q.scenes.size();i++){var f=q.scenes.get(i);if(f.mode()==me.copimine.fabric.OverloadSceneFrame.INTRO){ok(f.age()>=0&&f.age()<=144,"invalid virtual age");if(q==peers.getFirst()&&(i==0||f.age()%20==0))out("SCENE mode=INTRO virtualAge=%d realSince=%d vents=%d",f.age(),introStart<0?0:now-introStart,f.vents().size());}else if(f.mode()==me.copimine.fabric.OverloadSceneFrame.AMBIENT&&q==peers.getFirst()&&q.scenes.subList(0,i).stream().noneMatch(x->x.mode()==me.copimine.fabric.OverloadSceneFrame.AMBIENT))out("SCENE mode=AMBIENT virtualAge=%d realSince=%d vents=%d",f.age(),now-introStart,f.vents().size());}sceneCursor.put(q.p.getUUID(),i);int j=infernoCursor.getOrDefault(q.p.getUUID(),0);for(;j<q.infernos.size();j++){var f=q.infernos.get(j);var st=infernoStages.computeIfAbsent(f.kind(),k->new TreeSet<>());if(st.add(f.stage()))out("INFERNO kind=%d stage=%d spans=%d age=%d",f.kind(),f.stage(),f.spans().size(),f.age());if(f.stage()==me.copimine.fabric.InfernoFrame.LIVE&&f.kind()!=0)liveRare.add(f.id());}infernoCursor.put(q.p.getUUID(),j);}
  if(now%200==0){var q=peers.getFirst().p;out("TRACE tick=%d phase=%d vulnerable=%s bossHp=%f bossPos=%s p=%s playerPos=%s distance=%f onground=%s los=%s strength=%f hp=%f",now,g.phase(),r.bossVulnerable(g),g.getHealth(),g.position(),q.getGameProfile().name(),q.position(),q.distanceTo(g),q.onGround(),q.hasLineOfSight(g),q.getAttackStrengthScale(.5f),q.getHealth());}
  if(g.phase()==1){if(r.bossVulnerable(g))for(int i=0;i<peers.size();i++)combat(peers.get(i),g,i,now);return;}
  if(g.phase()==2&&introStart<0){introStart=now;hpIntro=g.getHealth();introHitsStart=totalHits;preIntroPhysical=damageEvents;out("NATURAL_TRANSITION_II_III tick=%d hp=%.5f cast=%d duration=%d",now,hpIntro,g.cast(),g.castTicks());ok(Math.abs(hpIntro-.5f*initialHp)<.002,"wrong phase floor");}
  recordSpecials();if(now%4==0)FurnaceFixture.sample(fixture);if(g.phase()==2&&introEnd<0){if(cold.equals("first")&&now-introStart>=400&&r.state().bossRepelDone){var save=RiftService.class.getDeclaredMethod("save");save.setAccessible(true);ok((boolean)save.invoke(r),"real native checkpoint save");long remaining=r.state().cooldowns.getOrDefault("transition",-1L);ok(remaining>250&&remaining<350,"actual saved remaining "+remaining);Files.writeString(Path.of("cold-owned-mask"),Long.toString(remaining));fixture.verifyAuthor();out("COLD_CHECKPOINT realAge=%d remaining=%d repelDone=true authorBlocks=%d",now-introStart,remaining,fixture.author.size());done=true;s.halt(false);return;}if(!r.bossVulnerable(g)){ok(g.cast()==27&&g.castTicks()==720,"incorrect synchronized cast duration "+g.cast()+"/"+g.castTicks());ok(g.getHealth()==hpIntro&&totalHits==introHitsStart,"damage accepted in cinematic");if(cold.equals("resume"))ok(r.state().bossRepelDone,"one-time repel reset during resumed intro");var q=peers.getFirst();if(now-introStart<180&&attempts<3){
    // Position only: the production damage gate and native attack packet remain untouched.
    // The old movement trial could never reach a boss near the actual arena edge.
    if((now-introStart)%30==5){
      for(int k=0;k<24;k++){
       double ang=k*Math.PI/12;Vec3 at=new Vec3(g.getX()+Math.cos(ang)*2.1,g.getY(),g.getZ()+Math.sin(ang)*2.1);
       if(r.arena().distanceSqr(at.x,at.z)>Math.pow(r.arena().radius()-1,2)||!w.noBlockCollision(q.p,q.p.getBoundingBox().move(at.subtract(q.p.position()))))continue;
       diagnosticSeat(q,g,at,true);
       if(q.p.distanceTo(g)<3&&q.p.hasLineOfSight(g))break;
      }
    }
    if(q.p.distanceTo(g)<3&&q.p.getAttackStrengthScale(.5f)>=.9f&&q.p.hasLineOfSight(g)){select(q.p,0);q.p.connection.handleAttack(new ServerboundAttackPacket(g.getId()));attempts++;}
   }for(int i=1;i<peers.size();i++)if(peers.get(i).p.distanceTo(g)<5)move(peers.get(i),g,7,.16);if(now-introStart>730)throw new AssertionError("never left cinematic");return;}
   introEnd=now;int actual=introEnd-introStart;if(cold.equals("resume")){ok(Math.abs(actual-storedRemaining)<=4,"resumed countdown restarted or stuck actual="+actual+" remaining="+storedRemaining);ok(r.state().bossRepelDone,"repel ledger lost");ok(g.getHealth()==hpIntro&&totalHits==introHitsStart,"resumed intro damage leak");out("COLD_REMAINING_PASS expected=%d actual=%d repelDone=true",storedRemaining,actual);}else ok(actual>=718&&actual<=724,"wrong real intro duration "+actual);ok(g.getHealth()==hpIntro&&totalHits==introHitsStart,"damage leaked during intro");ok(attempts>0||cold.equals("resume"),"did not exercise real attack rejection");out("INTRO_PASS realTicks=%d virtualEnd=144 attemptedNativeAttacks=%d accepted=0 oldDamageReceipts=%d cinematicDamage=%d",actual,attempts,preIntroPhysical,damageEvents-preIntroPhysical);
  }
  if(cold.equals("resume")){var q=peers.getFirst();combat(q,g,0,now);if(totalHits>introHitsStart){ok(r.bossVulnerable(g)&&g.getHealth()<hpIntro,"boss remained immune after restored countdown");fixture.verifyAuthor();ok(r.stop(q.p)==1,"stop restored practice");int before=q.scenes.size();fixture.drain(q);ok(r.phase()!=me.copimine.endevent.domain.EventPhase.BOSS_ACTIVE,"stop still active");ok(r.boss(q.p,3)==1,"restarting practice");resetChecked=true;out("COLD_NATIVE_PASS actualSecondProcess=true postResumeNativeHit=true repelOnce=true clearAndNewAttempt=true priorFrames=%d authorBlocks=%d",before,fixture.author.size());r.stop(q.p);done=true;s.halt(false);}else ok(now-introEnd<500,"no actual post-resume damage");return;}
  if(g.phase()>=3||r.phase()!=me.copimine.endevent.domain.EventPhase.BOSS_ACTIVE){if(transitionAt<0){transitionAt=now;finalHp=g.getHealth();}if(now-transitionAt<10)return;fixture.verifyAuthor();FurnaceFixture.exactRestored(fixture);ok(introEnd>0&&totalHits-introHitsStart>10&&damageEvents>preIntroPhysical,"no actual phase III battle");ok(infernoStages.getOrDefault(0,Set.of()).contains(me.copimine.fabric.InfernoFrame.LIVE),"floor absent");
 out("SPECIALS meteorImpact=%s enragedWithSummons=%s firstJet=%s secondJet=%s",meteor,forge,leftVent,rightVent);
 out("SOURCE_COUNTS melee=%d floor=%d indirect=%d whip=%d plate=%d jet=%d badYaw=%d all=%s",directMeleeContacts,floorContacts,indirectContacts,whipContacts,plateContacts,jetContacts,badYaw,damageSources);
 if(members>=3)ok(plateContacts>0&&poolContacts>0&&jetContacts>0&&badYaw==0,"missing native plate/pool or incorrect yaw");
 ok(impactMask==3,"missing thrown plates "+impactMask);
 ok(meteor&&forge&&leftVent&&rightVent,"missing active special or jet");
 ok(ForgeWallLease.owned.isEmpty()&&Arrays.stream(ForgeChains.plates).allMatch(Objects::isNull)&&!ForgeChains.kiln,"leaked wall or debris");
 ok(badYaw==0,"bad direct melee yaw="+badYaw+" directMelee="+directMeleeContacts+" sources="+damageSources);
 for(var q:peers){ok(q.scenes.stream().anyMatch(x->x.mode()==me.copimine.fabric.OverloadSceneFrame.INTRO)&&q.scenes.stream().anyMatch(x->x.mode()==me.copimine.fabric.OverloadSceneFrame.AMBIENT),"missing native cinematic admission for "+q.p.getGameProfile().name());var first=q.scenes.stream().filter(x->x.mode()==me.copimine.fabric.OverloadSceneFrame.INTRO).findFirst().orElseThrow();var ambient=q.scenes.stream().filter(x->x.mode()==me.copimine.fabric.OverloadSceneFrame.AMBIENT).findFirst().orElseThrow();ok(ambient.age()==144&&ambient.tick()-first.tick()>=718&&ambient.tick()-first.tick()<=724,"wire/server timing disagree "+first+"в†’"+ambient);out("VIEWER_PASS player=%s virtualWire0To144=true realTicks=%d frames=%d",q.p.getGameProfile().name(),ambient.tick()-first.tick(),q.scenes.size());}
   out("PASS naturalIIToIIIToIV=true participants=%d introTicks=%d rejectedAttacks=%d phaseIIIHits=%d bossDamageReceipts=%d melee=%d floor=%d indirect=%d whip=%d plate=%d jet=%d badYaw=%d floorFrames=%s legacyRarities=%d physicalHp=%.3f authorBlocks=%d elapsedTicks=%d",members,introEnd-introStart,attempts,totalHits-introHitsStart,damageEvents-preIntroPhysical,directMeleeContacts,floorContacts,indirectContacts,whipContacts,plateContacts,jetContacts,badYaw,infernoStages,liveRare.size(),finalHp,fixture.author.size(),now-begin);r.stop(peers.getFirst().p);done=true;s.halt(false);return;}
  ok(g.phase()==2&&now-begin<15000,"phase III timeout "+g.phase()+" physicalHp="+g.getHealth()+" hazard="+infernoStages);boolean study=now-introEnd<900||!meteor||!forge||!rightVent;if(now-introEnd>2200)study=false;
  if(now%100==0)out("SAMPLE tick=%d hp=%.4f cast=%d phaseIIIHits=%d hazards=%s",now,g.getHealth(),g.cast(),totalHits-introHitsStart,infernoStages);for(int i=0;i<peers.size();i++){var q=peers.get(i);ok(q.p.isAlive(),"native participant died during phase III "+q.p.getGameProfile().name());if(expose(q,g,i))continue;if(study){boolean food=needFood(q.p);if(!food)select(q.p,0);double want=switch(((now-introEnd)/150+i)%3){case 0->3.6;case 1->7.5;default->10.5;};move(q,g,want,.21);}else combat(q,g,i,now);}
 }catch(Throwable e){e.printStackTrace(System.out);out("FAIL hits=%d intro=%d/%d attempts=%d sources=%s badYaw=%d hazards=%s reason=%s",totalHits,introStart,introEnd,attempts,damageSources,badYaw,infernoStages,e.toString());done=true;s.halt(false);}}
}

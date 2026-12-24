package me.copimine.fabric.test;
import java.nio.file.*;import java.util.*;import java.nio.charset.StandardCharsets;
import com.mojang.authlib.GameProfile;import io.netty.channel.embedded.EmbeddedChannel;import io.netty.util.ReferenceCountUtil;
import me.copimine.fabric.dungeon.*;import me.copimine.dungeon.domain.Cuboid;
import net.fabricmc.api.DedicatedServerModInitializer;import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;import net.minecraft.network.Connection;import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.*;import net.minecraft.network.protocol.game.*;
import net.minecraft.server.MinecraftServer;import net.minecraft.server.level.*;import net.minecraft.server.network.CommonListenerCookie;import net.minecraft.server.players.NameAndId;
import net.minecraft.world.entity.*;import net.minecraft.world.entity.ai.attributes.Attributes;import net.minecraft.world.item.*;
import net.minecraft.world.level.GameType;import net.minecraft.world.level.block.*;import net.minecraft.world.phys.AABB;
import static me.copimine.fabric.dungeon.DungeonLayout.Kind.*;
public final class DungeonPartyFixture implements DedicatedServerModInitializer {
 static final String OWN="copimine.dungeon.progression.owned";
 record Peer(ServerPlayer p,EmbeddedChannel wire){}
 List<Peer> party=new ArrayList<>();Peer admin,guest;ServerLevel w;boolean done,actualDamage;int stage,t,kills,spawnAt;UUID last;
 List<DungeonProgression.ClearReceipt> clears=new ArrayList<>();Set<UUID> members=new HashSet<>();Map<BlockPos,net.minecraft.world.level.block.state.BlockState> baseline=new HashMap<>();
 static void ok(boolean b,String why){if(!b)throw new AssertionError(why);}
 static BlockPos p(int x,int y,int z){return new BlockPos(x,63+y,z);}
 static Cuboid b(int x,int y,int z,int xx,int yy,int zz){return new Cuboid(x,63+y,z,xx,63+yy,zz);}
 public static void main(String[] args)throws Exception{
    var l=new DungeonLayout();String d="minecraft:overworld";
    l=l.put(new DungeonLayout.Area("party_room",d,ROOM,b(-12,0,-12,12,8,12),true));
    l=l.put(new DungeonLayout.Area("party_trigger",d,TRIGGER,b(-7,0,-2,-4,0,1),true));
    l=l.put(new DungeonLayout.Area("party_exit",d,EXIT,b(9,0,-1,10,0,1),true));
    l=l.put(new DungeonLayout.Area("pin",d,GATE,b(-12,0,0,-12,2,0),false));
    l=l.put(new DungeonLayout.Area("pout",d,GATE,b(12,0,0,12,2,0),false));
    l=l.put(new DungeonLayout.Area("pw",d,WAVE,b(1,0,-2,4,3,2),true));
    l=l.put(new DungeonLayout.Area("ps",d,SPAWN,b(3,0,0,3,0,0),true));l.save(Path.of(args[0]));
 }
 public void onInitializeServer(){ok(Boolean.getBoolean("copimine.test.dungeonProgression"),"fixture disabled");
    ServerTickEvents.START_SERVER_TICK.register(s->{for(var q:party)q.p.connection.tick();if(admin!=null)admin.p.connection.tick();if(guest!=null)guest.p.connection.tick();});
    ServerTickEvents.END_SERVER_TICK.register(this::tick);}
 Peer join(MinecraftServer s,String n,boolean op,GameType type,double x,double z){
    var profile=new GameProfile(UUID.nameUUIDFromBytes(n.getBytes(StandardCharsets.UTF_8)),n);var cookie=CommonListenerCookie.createInitial(profile,false);
    var player=new ServerPlayer(s,w,profile,cookie.clientInformation());var c=new Connection(PacketFlow.SERVERBOUND);var wire=new EmbeddedChannel(c);
    if(op)s.getPlayerList().op(new NameAndId(profile));s.getPlayerList().placeNewPlayer(c,player,cookie);
    player.setGameMode(type);player.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);player.setHealth(100);
    player.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());var peer=new Peer(player,wire);player.connection.teleport(x,63,z,0,0);drain(peer);return peer;
 }
 void drain(Peer p){if(p==null)return;ClientboundPlayerPositionPacket teleport=null;for(Object o;(o=p.wire.readOutbound())!=null;){try{
    if(o instanceof ClientboundPlayerPositionPacket q)teleport=q;if(o instanceof ClientboundKeepAlivePacket k)p.p.connection.handleKeepAlive(new ServerboundKeepAlivePacket(k.getId()));
 }finally{ReferenceCountUtil.release(o);}}
 if(teleport!=null&&teleport.relatives().isEmpty()){var c=teleport.change();var v=c.position();p.p.connection.resetPosition();p.p.connection.handleAcceptTeleportPacket(new ServerboundAcceptTeleportationPacket(teleport.id(),v.x,v.y,v.z,c.yRot(),c.xRot()));}}
 void snap(Peer q,double x,double z){q.p.snapTo(x,63,z,0,0);q.p.connection.resetPosition();q.p.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);}
 boolean cmd(MinecraftServer s,Peer q,String c){int[] answer={0};s.getCommands().performPrefixedCommand(q.p.createCommandSourceStack().withCallback((success,n)->answer[0]=success?n:0),c);return answer[0]>0;}
 int apples(Peer q){int n=0;for(int i=0;i<36;i++){var a=q.p.getInventory().getItem(i);if(a.is(Items.GOLDEN_APPLE))n+=a.getCount();}return n;}
 boolean closed(boolean close){for(int x:new int[]{-12,12})for(int y=0;y<3;y++){var state=w.getBlockState(p(x,y,0));if(close?state.getBlock()!=RuneGate.PANEL:!state.isAir())return false;}return true;}
 void tick(MinecraftServer s){if(done||s.getTickCount()<25)return;int n=s.getTickCount();try{
   for(var q:party)drain(q);drain(admin);drain(guest);
   if(stage==0){
      ok(s.getLocalIp().equals("127.0.0.1")&&Files.exists(Path.of("loopback-fixture.marker")),"isolated only");
      w=s.overworld();s.getGameRules().set(net.minecraft.world.level.gamerules.GameRules.RANDOM_TICK_SPEED,0,s);for(int x=-2;x<=2;x++)for(int z=-2;z<=2;z++)w.getChunk(x,z);
      for(int y=0;y<=8;y++)for(int x=-12;x<=12;x++)for(int z=-12;z<=12;z++){
        if(Math.abs(x)==12&&z==0&&y<3)continue;
        if(Math.abs(x)==12||Math.abs(z)==12||y==8){var q=p(x,y,z);w.setBlock(q,Blocks.DEEPSLATE_BRICKS.defaultBlockState(),3);baseline.put(q,w.getBlockState(q));}}
      admin=join(s,"PartyAuthor",true,GameType.CREATIVE,10.5,.5);guest=join(s,"PartyGuest",false,GameType.SURVIVAL,5.5,4.5);
      for(int i=0;i<10;i++){var q=join(s,"GroupMember"+i,false,GameType.SURVIVAL,-9.5+i%2, -4.5+i/2);party.add(q);members.add(q.p.getUUID());}
      DungeonProgression.onCompletion(clears::add);
      ok(cmd(s,admin,"/dunencounter draft party party_room party_trigger pin party_exit pout 1"),"draft");
      ok(cmd(s,admin,"/dunencounter wave party pw ps zombie 2 24 7 .25"),"configured wave");
      ok(cmd(s,admin,"/dunencounter reward-at party copimine_qa:reward 10 63 0"),"explicit reward");
      stage=10;t=n;return;
   }
   if(stage==10){if(n-t<45)return;ok(cmd(s,admin,"/dunencounter publish party"),"publish after loaded native doors reconcile");
      for(int i=0;i<10;i++)snap(party.get(i),-6.5+i%4,-1.5+i/4);stage=1;t=n;return;
   }
   ok(n-t<1000,"party timeout");
   var foes=w.getEntitiesOfClass(Mob.class,new AABB(-13,62,-13,13,72,13),m->m.isAlive()&&m.entityTags().contains(OWN));
   if(!foes.isEmpty()){
      var m=foes.getFirst();if(!Objects.equals(last,m.getUUID())){last=m.getUUID();spawnAt=n;ok(foes.size()==1&&closed(true),"native cap/doors");
        var target=party.getFirst();snap(target,2.1,0.5);ok(!m.hurtServer(w,w.damageSources().playerAttack(guest.p),20),"guest attack allowed");}
      var hero=party.getFirst();if(hero.p.getHealth()<=93.1)actualDamage=true;
      if(n-spawnAt>=60&&actualDamage){snap(hero,m.getX()-1.6,m.getZ());hero.p.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(120);hero.p.attack(m);if(!m.isAlive())kills++;}
      return;
   }
   if(clears.size()==1){var c=clears.getFirst();ok(kills==2&&new HashSet<>(c.eligible()).equals(members)&&actualDamage&&closed(false),"10-player clear receipt or configured damage");
      for(var q:party)ok(apples(q)==1,"missing or duplicate personal reward");
      ok(apples(guest)==0&&apples(admin)==0,"unrelated account received payout");for(var e:baseline.entrySet())ok(w.getBlockState(e.getKey()).equals(e.getValue()),"author blocks changed");
      System.out.printf("DUN_STUDIO_TEN_PARTY_PASS members=%d actualKills=%d ownerRewardEach=1 outsider=0 configuredDamageObserved=%b protectedBlocks=%d exactReceipt=true%n",members.size(),kills,actualDamage,baseline.size());done=true;s.halt(false);
   }
 }catch(Throwable e){e.printStackTrace();done=true;s.halt(false);}}
}

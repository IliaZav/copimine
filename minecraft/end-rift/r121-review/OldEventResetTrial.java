package me.copimine.fabric.event;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.ReferenceCountUtil;
import java.nio.file.*;
import java.util.*;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import me.copimine.endevent.domain.EventPhase;
import me.copimine.fabric.anticheat.FixturePeer;
import me.copimine.fabric.auth.AuthModule;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.level.GameType;

public final class OldEventResetTrial implements DedicatedServerModInitializer {
 static final long GENERATION=1798376326507L;
 static void require(boolean ok,String msg){if(!ok)throw new IllegalStateException(msg);}
 int elapsed,step;boolean done;
 ServerPlayer admin,regular;
 EmbeddedChannel adminChannel,regularChannel;
 ServerPlayer peer(MinecraftServer s,String name,boolean op)throws Exception{
  var profile=new GameProfile(UUID.nameUUIDFromBytes(("R41OldEventResetQA:"+name).getBytes(java.nio.charset.StandardCharsets.UTF_8)),name);
  var cookie=CommonListenerCookie.createInitial(profile,false);
  var player=new ServerPlayer(s,s.overworld(),profile,cookie.clientInformation());
  var conn=new Connection(PacketFlow.SERVERBOUND);var ch=new EmbeddedChannel(conn);
  var address=Connection.class.getDeclaredField("address");address.setAccessible(true);address.set(conn,new java.net.InetSocketAddress("127.0.0.1",op?44001:44002));
  s.getPlayerList().placeNewPlayer(conn,player,cookie);player.setGameMode(GameType.SURVIVAL);
  if(op)s.getPlayerList().op(player.nameAndId());
  FixturePeer.join(player,ch);
  if(op)adminChannel=ch;else regularChannel=ch;
  return player;
 }
 void drain(EmbeddedChannel c){if(c==null)return;for(Object o;(o=c.readOutbound())!=null;)ReferenceCountUtil.release(o);}
 @Override public void onInitializeServer(){ServerTickEvents.END_SERVER_TICK.register(this::tick);}
 void tick(MinecraftServer s){
  if(done)return;
  elapsed++;
  try {
   if(elapsed<40)return;
   require("127.0.0.1".equals(s.getLocalIp())&&Files.isRegularFile(Path.of("loopback-fixture.marker"))&&Files.isRegularFile(Path.of("old-event-reset-only.marker")),"isolated fixture only");
   require(elapsed<600,"test timeout");
   var r=RiftService.get();require(r!=null,"event unavailable");
   var directory=Path.of("config/copimine");
   if(step==0){
    require(s.getPlayerCount()==0&&AuthModule.required(),"auth enabled/empty initial player set");
    if(Boolean.getBoolean("qa.oldReset.cold")){
     require(!r.active()&&r.state()==null&&r.phase()==EventPhase.UNCONFIGURED&&!Files.exists(directory.resolve("event.properties")),"native reset not persistent");
     System.out.println("OLD_EVENT_RESET_COLD_PASS unconfigured=true stateAbsent=true");done=true;s.halt(false);return;
    }
    require(r.state()!=null&&r.state().generation==GENERATION&&r.state().wave==1&&!r.state().official&&r.phase()==EventPhase.RECOVERY_REQUIRED&&r.state().roster.size()==1,"unexpected actual old event identity");
    var level=s.overworld();for(int x=121;x<=134;x++)for(int z=121;z<=134;z++)level.getChunk(x,z);
    require(!Files.exists(directory.resolve("cmend-core.properties")),"unexpected core settings");
    admin=peer(s,"ResetQAAdmin",true);regular=peer(s,"ResetQARegular",false);
    require(!AuthModule.isAuthenticated(admin)&&!AuthModule.isAuthenticated(regular),"auth bypass");
    var pw=System.getenv("CM_TEST_PASSWORD");require(pw!=null&&pw.length()>16,"fixture credential");
    s.getCommands().performPrefixedCommand(admin.createCommandSourceStack(),"register "+pw+" "+pw);
    step=1;return;
   }
   drain(adminChannel);drain(regularChannel);
   if(step==1&&AuthModule.isAuthenticated(admin)){
    s.getCommands().performPrefixedCommand(regular.createCommandSourceStack(),"register "+System.getenv("CM_TEST_PASSWORD")+" "+System.getenv("CM_TEST_PASSWORD"));
    step=2;return;
   }
   if(step==2&&AuthModule.isAuthenticated(regular)){
    require(!r.state().roster.contains(admin.getUUID())&&!r.state().roster.contains(regular.getUUID()),"fixture cannot impersonate original event participant");
    s.getCommands().performPrefixedCommand(regular.createCommandSourceStack(),"cmend stop");
    require(r.state()!=null&&r.state().generation==GENERATION&&r.phase()==EventPhase.RECOVERY_REQUIRED,"regular player reset");
    require(AuthModule.isAuthenticated(admin)&&AuthModule.isAuthenticated(regular),"native AuthMe not ready");
    s.getCommands().performPrefixedCommand(admin.createCommandSourceStack(),"cmend stop");
    require(r.state()==null&&r.phase()==EventPhase.UNCONFIGURED&&!r.active(),"native reset refused");
    require(!Files.exists(directory.resolve("event.properties"))&&!Files.exists(directory.resolve("cmend-core.properties")),"unexpected reset disk state");
    s.saveEverything(true,true,false);
    System.out.println("OLD_EVENT_RESET_NATIVE_PASS oldGeneration="+GENERATION+" authRequired=true ordinaryDenied=true adminApproved=true cleanupCompleted=true stateAbsent=true");
    done=true;s.halt(false);return;
   }
  }catch(Throwable e){System.err.println("OLD_EVENT_RESET_FAIL "+e.getClass().getName()+": "+e.getMessage());done=true;s.halt(false);}
 }
}

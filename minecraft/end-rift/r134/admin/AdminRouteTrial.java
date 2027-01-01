package me.copimine.fabric.admin;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.ReferenceCountUtil;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import me.copimine.fabric.Protocol;
import me.copimine.fabric.auth.AuthModule;
import me.copimine.fabric.anticheat.FixturePeer;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.impl.networking.RegistrationPayload;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.level.GameType;
public final class AdminRouteTrial implements DedicatedServerModInitializer {
    record Peer(ServerPlayer player,EmbeddedChannel channel){}
    private boolean ran; private com.mojang.brigadier.CommandDispatcher<net.minecraft.commands.CommandSourceStack> dispatcher;
    private static void require(boolean b,String why){if(!b)throw new AssertionError(why);}
    private static Peer connect(MinecraftServer server,String name,boolean op,boolean hub,int port)throws Exception{
        var profile=new GameProfile(UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8)),name);
        var cookie=CommonListenerCookie.createInitial(profile,false);
        var player=new ServerPlayer(server,server.overworld(),profile,cookie.clientInformation());
        var connection=new Connection(PacketFlow.SERVERBOUND);var channel=new EmbeddedChannel(connection);
        var address=Connection.class.getDeclaredField("address");address.setAccessible(true);
        address.set(connection,new InetSocketAddress("127.0.0.1",port));
        server.getPlayerList().placeNewPlayer(connection,player,cookie);
        if(op)server.getPlayerList().op(player.nameAndId());
        FixturePeer.join(player,channel);
        player.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
        var ids=new ArrayList<net.minecraft.resources.Identifier>();
        ids.add(DeskFrame.ID.id());ids.add(Protocol.AdminFrame.ID.id());ids.add(Protocol.WorldFrame.ID.id());
        if(hub)ids.add(AdminHubWire.SyncFrame.ID.id());
        player.connection.handleCustomPayload(new ServerboundCustomPayloadPacket(new RegistrationPayload(RegistrationPayload.REGISTER,ids)));
        require(ServerPlayNetworking.canSend(player,DeskFrame.ID),"fixture legacy capability");
        require(ServerPlayNetworking.canSend(player,AdminHubWire.SyncFrame.ID)==hub,"fixture hub capability");
        player.setGameMode(GameType.SURVIVAL);
        drain(channel);return new Peer(player,channel);
    }
    private static List<Object> drain(EmbeddedChannel ch){
        List<Object> payloads=new ArrayList<>();
        for(Object p;(p=ch.readOutbound())!=null;){
            if(p instanceof ClientboundCustomPayloadPacket c) payloads.add(c.payload());
            ReferenceCountUtil.release(p);
        }return payloads;
    }
    private static void route(MinecraftServer server,Peer who,String cmd,int expectedTab){
        drain(who.channel());
        server.getCommands().performPrefixedCommand(who.player().createCommandSourceStack(),cmd);
        var out=drain(who.channel());
        var hubs=out.stream().filter(p->p instanceof AdminHubWire.SyncFrame).map(p->(AdminHubWire.SyncFrame)p).toList();
        var legacy=out.stream().filter(p->p instanceof DeskFrame || p instanceof Protocol.AdminFrame).count();
        require(legacy==0,cmd+" emitted "+legacy+" legacy frame(s)");
        require(hubs.size()==(expectedTab<0?0:1),cmd+" hub count="+hubs.size());
        if(expectedTab>=0)require(hubs.getFirst().openTab()==expectedTab,cmd+" wrong tab="+hubs.getFirst().openTab());
        System.out.println("ADMIN_ROUTE "+who.player().getGameProfile().name()+" /"+cmd+" hub="+hubs.size()+" legacy="+legacy);
    }
    @Override public void onInitializeServer(){
       net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback.EVENT.register((d,a,e)->dispatcher=d);
       ServerTickEvents.END_SERVER_TICK.register(server->{
         if(ran||server.getTickCount()<45)return;
         ran=true;
         try {
           // Synthetic authentication state is installed ONLY in this disposable signed loopback fixture.
           require("127.0.0.1".equals(server.getLocalIp()) && Files.exists(Path.of("loopback-fixture.marker"))
             && Boolean.getBoolean("copimine.ac.testMode") && "fixture.bin".equals(System.getProperty("copimine.play.path")),"unsafe fixture");
           require(!AuthModule.required(),"fixture auth must start disabled");
           var admin=connect(server,"RouteAdmin",true,true,47101);
           var noHub=connect(server,"OldRouteAdmin",true,false,47102);
           var guest=connect(server,"RouteGuest",false,true,47103);
           var unverified=connect(server,"RouteNoAuth",true,true,47104);
           // Preserve real server authorization logic; supply known-authenticated synthetic sessions only.
           var required=AuthModule.class.getDeclaredField("required"); required.setAccessible(true); required.setBoolean(null,true);
           var field=AuthModule.class.getDeclaredField("authenticated");field.setAccessible(true);
           @SuppressWarnings("unchecked") var authenticated=(Set<Object>)field.get(null);
           authenticated.add(admin.player().connection);authenticated.add(noHub.player().connection);authenticated.add(guest.player().connection);
           require(AdminHubServer.isAdmin(server,admin.player()),"fixture admin not recognized");
           require(AdminHubServer.isAdmin(server,noHub.player()),"fixture old admin not recognized");
           require(!AdminHubServer.isAdmin(server,guest.player()),"fixture guest unexpectedly admin");
           require(!AdminHubServer.isAdmin(server,unverified.player()),"fixture unverified unexpectedly admin");
           for(var command:List.of("admin","cmadmin","cmadmin gui","cmadmin classic","cmhub"))route(server,admin,command,0);
           route(server,admin,"admin players",1);route(server,admin,"cmhub players",1);
           for(var command:List.of("admin","cmadmin","cmadmin gui","cmadmin classic","cmhub","admin players")){
              route(server,noHub,command,-1);route(server,guest,command,-1);route(server,unverified,command,-1);
           }
           var root=dispatcher.getRoot();
           var cm=root.getChild("cmadmin");
           for(String cmd:List.of("heal","feed","clear","inventory","finance","help"))require(cm.getChild(cmd)!=null,"lost existing command: "+cmd);
           // The separate, explicitly requested world editor stays distinct.
           drain(admin.channel());
           server.getCommands().performPrefixedCommand(admin.player().createCommandSourceStack(),"cmworld gui");
           var world=drain(admin.channel());
           require(world.stream().anyMatch(x->x instanceof Protocol.WorldFrame), "separate /cmworld gui lost");
           require(world.stream().noneMatch(x->x instanceof DeskFrame||x instanceof Protocol.AdminFrame), "world editor emitted admin legacy");
           System.out.println("ADMIN_ROUTING_PASS");
         }catch(Throwable t){System.err.println("TRIAL_FAIL "+t);t.printStackTrace(System.err);}
         finally{server.halt(false);}
       });
    }
}



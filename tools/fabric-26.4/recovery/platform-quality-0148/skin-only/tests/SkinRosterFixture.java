package me.copimine.fabric.test;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.lang.reflect.Field;
import java.util.Map;
import java.util.UUID;
import javax.imageio.ImageIO;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.ReferenceCountUtil;
import me.copimine.fabric.skins.SiteSkinPayload;
import me.copimine.fabric.skins.SiteSkins;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.impl.networking.RegistrationPayload;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ClientboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ServerboundKeepAlivePacket;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;

/** A legitimate slow-load client catches up with an existing selected skin after negotiation. */
public final class SkinRosterFixture implements DedicatedServerModInitializer {
    private static final UUID SUBJECT=UUID.fromString("d67d549f-7c5b-4d7b-b4f3-6cd1360adea3");
    private static final UUID OBSERVER=UUID.fromString("5bb7b42c-f472-431c-bfd6-b0d176963bb4");
    private final SiteSkins sync=new SiteSkins();
    private ServerPlayer viewer;
    private EmbeddedChannel viewerWire;
    private ServerPlayer subject;
    private EmbeddedChannel subjectWire;
    private int stage=0,hits=0;
    private boolean done;

    @Override public void onInitializeServer(){
        if(!Boolean.getBoolean("copimine.test.skinRoster"))throw new IllegalStateException("isolated fixture only");
        ServerTickEvents.END_SERVER_TICK.register(this::endTick);
    }
    private static void must(boolean condition,String message){if(!condition)throw new AssertionError(message);}
    private void endTick(MinecraftServer server){
        if(done || server.getTickCount()<25)return;
        try{
            if(viewer!=null){drain(subject,subjectWire,false);drain(viewer,viewerWire,true);}
            if(server.getTickCount()%20!=0)return;
            if(stage==0){
                subject=join(server,SUBJECT,"SkinSubject",false);viewer=join(server,OBSERVER,"SkinObserver",true);
                must(!viewer.connection.hasClientLoaded()&&!ServerPlayNetworking.canSend(viewer,SiteSkinPayload.ID),"observer starts not negotiated or loaded");
                var image=new BufferedImage(64,64,BufferedImage.TYPE_INT_ARGB);
                for(int y=0;y<64;y++)for(int x=0;x<64;x++)image.setRGB(x,y,0xff649d91);
                var out=new ByteArrayOutputStream();ImageIO.write(image,"PNG",out);
                Field field=SiteSkins.class.getDeclaredField("delivered");field.setAccessible(true);
                @SuppressWarnings("unchecked") var cache=(Map<UUID,SiteSkinPayload>)field.get(sync);
                cache.put(SUBJECT,new SiteSkinPayload(SUBJECT,true,out.toByteArray()));
                sync.tick(server);stage++;return;
            }
            if(stage==1){
                must(hits==0,"should not deliver to unnegotiated observer");
                viewer.connection.handleCustomPayload(new ServerboundCustomPayloadPacket(new RegistrationPayload(RegistrationPayload.REGISTER,java.util.List.of(SiteSkinPayload.ID.id()))));
                must(ServerPlayNetworking.canSend(viewer,SiteSkinPayload.ID),"real native channel enrollment");
                must(!viewer.connection.hasClientLoaded(),"negotiated before the player loaded payload");
                sync.tick(server);stage++;return;
            }
            if(stage==2){
                must(hits==0,"roster transmitted before client declares that it has loaded");
                viewer.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
                must(viewer.connection.hasClientLoaded(),"native client-load receipt");
                sync.tick(server);stage++;return;
            }
            if(stage==3){
                must(hits==1,"cached skin never reaches a late ready client: delivered="+hits);
                sync.tick(server);stage++;return;
            }
            must(hits==1,"unchanged texture sent again after backfill");
            sync.close();done=true;
            System.out.println("SITE_SKIN_ROSTER_NATIVE_PASS lateNegotiation=true readyReceipt=true textureOnce=true slimPreserved=true");
            server.halt(false);
        }catch(Throwable failure){done=true;sync.close();System.err.println("SITE_SKIN_ROSTER_NATIVE_RED: "+failure.getMessage());failure.printStackTrace();server.halt(false);}
    }
    private ServerPlayer join(MinecraftServer server,UUID identity,String name,boolean watched){
        var profile=new GameProfile(identity,name);
        var cookie=CommonListenerCookie.createInitial(profile,false);
        var player=new ServerPlayer(server,server.overworld(),profile,cookie.clientInformation());
        var connection=new Connection(PacketFlow.SERVERBOUND);
        var wire=new EmbeddedChannel(connection);
        if(watched)viewerWire=wire;else subjectWire=wire;
        server.getPlayerList().placeNewPlayer(connection,player,cookie);
        return player;
    }
    private void drain(ServerPlayer player,EmbeddedChannel wire,boolean watched){
        for(Object packet;(packet=wire.readOutbound())!=null;){
            if(packet instanceof ClientboundKeepAlivePacket keep)player.connection.handleKeepAlive(new ServerboundKeepAlivePacket(keep.getId()));
            if(watched && packet instanceof ClientboundCustomPayloadPacket custom && custom.payload() instanceof SiteSkinPayload value){
                must(value.player().equals(SUBJECT)&&value.slim()&&SiteSkinPayload.boundedPng(value.png()),"unexpected payload/attributes");hits++;
            }
            ReferenceCountUtil.release(packet);
        }
    }
}

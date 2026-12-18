package me.copimine.fabric.test;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.ReferenceCountUtil;
import java.nio.file.*;
import java.util.*;
import java.security.MessageDigest;
import me.copimine.fabric.auth.AuthModule;
import me.copimine.fabric.skins.SiteSkinPayload;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.impl.networking.RegistrationPayload;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.network.protocol.game.ServerboundChatCommandPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

public final class SiteNativeFixture implements DedicatedServerModInitializer {
    record Actor(ServerPlayer player, EmbeddedChannel channel, String key){}
    private final Path exchange = Path.of("fixture");
    private Actor owner, observer;
    private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    private static final String CODE_PREFIX = "Код привязки CopiMine: ";
    private static final String PASS = System.getenv("FIXTURE_GAME_PASSWORD");
    private int start, stage;

    @Override public void onInitializeServer(){
        if(!Boolean.getBoolean("copimine.test.site") || PASS==null || !PASS.matches("[a-z0-9]{24}"))
            throw new IllegalStateException("dedicated test only");
        ServerTickEvents.END_SERVER_TICK.register(this::tick);
    }

    private Actor join(MinecraftServer s,String name,String key,double dx){
        var profile=new GameProfile(UUID.fromString(System.getProperty("fixture."+key)),name);
        var cookie=CommonListenerCookie.createInitial(profile,false);
        var player=new ServerPlayer(s,s.overworld(),profile,cookie.clientInformation());
        var connection=new Connection(PacketFlow.SERVERBOUND);
        var channel=new EmbeddedChannel(connection);
        s.getPlayerList().placeNewPlayer(connection,player,cookie);
        player.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
        var spawn=s.overworld().getRespawnData().pos();
        player.snapTo(spawn.getX()+.5+dx,spawn.getY()+1,spawn.getZ()+.5,0,0);
        player.connection.handleCustomPayload(new ServerboundCustomPayloadPacket(
            new RegistrationPayload(RegistrationPayload.REGISTER,List.of(SiteSkinPayload.ID.id()))));
        check(ServerPlayNetworking.canSend(player,SiteSkinPayload.ID),"site skin channel not negotiated");
        return new Actor(player,channel,key);
    }

    private void save(String name,String value)throws Exception{
        var pending=exchange.resolve(name+".part");
        Files.writeString(pending,value);
        Files.move(pending,exchange.resolve(name),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
    }

    private void drain(Actor actor)throws Exception {
        actor.player().doTick();
        for(Object packet;(packet=actor.channel().readOutbound())!=null;)try {
            if(packet instanceof ClientboundSystemChatPacket chat){
                var message=chat.content().getString();
                if(message.startsWith(CODE_PREFIX)){
                    check(actor==owner,"private code sent to wrong connection");
                    check(AuthModule.isAuthenticated(owner.player()),"code delivered before real game login");
                    String code=message.substring(CODE_PREFIX.length(),CODE_PREFIX.length()+8);
                    check(code.matches("[23456789ABCDEFGHJKLMNPQRSTUVWXYZ]{8}"),"invalid delivered code");
                    save("code",code);
                }
            }
            if(packet instanceof ClientboundCustomPayloadPacket payload
                    && payload.payload() instanceof SiteSkinPayload skin){
                check(AuthModule.isAuthenticated(actor.player()),"skin sent before real game login");
                check(skin.player().equals(owner.player().getUUID()),"skin attributed to unexpected target");
                String prefix=actor.key()+"-";
                if(skin.png().length==0){ save(prefix+"reset","true");continue; }
                String sha=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(skin.png()));
                save(prefix+(skin.slim()?"slim":"wide"),sha);
            }
        }finally{ReferenceCountUtil.release(packet);}
    }

    private void tick(MinecraftServer s){
        try {
            int now=s.getTickCount();
            if(stage==0 && now>=10){
                start=now;
                check(AuthModule.required(),"real game auth disabled");
                owner=join(s,"NativeSkinQA","owner",0);
                observer=join(s,"NativeSeeQA","observer",3);
                check(!AuthModule.isAuthenticated(owner.player())&&!AuthModule.isAuthenticated(observer.player()),"fixture already signed in");
                save("unsigned","true");stage=1;
            }else if(stage==1&&Files.isRegularFile(exchange.resolve("login"))){
                owner.player().connection.handleChatCommand(new ServerboundChatCommandPacket("login "+PASS));
                observer.player().connection.handleChatCommand(new ServerboundChatCommandPacket("login "+PASS));
                stage=2;
            }else if(stage==2&&AuthModule.isAuthenticated(owner.player())&&AuthModule.isAuthenticated(observer.player())){
                owner.player().getInventory().add(new ItemStack(Items.COMPASS,1));
                owner.player().getEnderChestInventory().setItem(0,new ItemStack(Items.CLOCK,1));
                save("signed-in","true");stage=3;
            }else if(stage==3&&Files.isRegularFile(exchange.resolve("done"))){
                System.out.println("COPIMINE_SITE_NATIVE_FIXTURE PASS");
                stage=5;s.halt(false);
            }
            if(stage>0&&stage<5){
                check(now-start<3200,"fixture exceeded tick budget");
                drain(owner);drain(observer);
            }
        }catch(Throwable failed){
            failed.printStackTrace();System.err.println("COPIMINE_SITE_NATIVE_FIXTURE FAIL");
            stage=5;s.halt(false);
        }
    }
}

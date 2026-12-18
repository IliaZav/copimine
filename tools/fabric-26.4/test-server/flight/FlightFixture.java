package me.copimine.fabric.test;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import me.copimine.fabric.artifacts.Artifacts;
import me.copimine.fabric.mixin.SavePlayer;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.Connection;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.config.PrepareSpawnTask;
import net.minecraft.server.players.NameAndId;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.LevelResource;

public final class FlightFixture implements DedicatedServerModInitializer {
    static final UUID[] IDS={
        UUID.fromString("5b2b7713-331e-419d-b60b-031518c36881"),
        UUID.fromString("5b2b7713-331e-419d-b60b-031518c36882"),
        UUID.fromString("5b2b7713-331e-419d-b60b-031518c36883")};
    static final String[] NAMES={"WingsFixture","ExternalFlight","CreativeFlight"};
    boolean done;
    int index;
    PrepareSpawnTask spawn;
    GameProfile profile;
    @Override public void onInitializeServer(){
        if(!Boolean.getBoolean("copimine.test.flight"))throw new IllegalStateException("flight test-only mod");
        ServerTickEvents.END_SERVER_TICK.register(this::tick);
    }
    void tick(MinecraftServer server){
        if(done||server.getTickCount()<25)return;
        try{
            if(spawn==null){
                profile=new GameProfile(IDS[index],NAMES[index]);
                spawn=new PrepareSpawnTask(server,new NameAndId(profile));
                spawn.start(packet->{});
                return;
            }
            if(!spawn.tick())return;
            var cookie=CommonListenerCookie.createInitial(profile,false);
            var connection=new Connection(PacketFlow.SERVERBOUND);
            new EmbeddedChannel(connection);
            var player=spawn.spawnPlayer(connection,cookie);
            spawn.close();spawn=null;
            if(System.getProperty("copimine.test.flight.mode").equals("capture"))capture(server,player);
            else {
                System.out.printf("COPIMINE_FLIGHT_RELOAD %s %s mayfly=%b flying=%b%n",
                        profile.name(),player.gameMode(),player.getAbilities().mayfly,player.getAbilities().flying);
                if(index==2){
                    if(player.gameMode()!=GameType.CREATIVE||!player.getAbilities().mayfly)
                        throw new AssertionError("vanilla Creative flight was revoked");
                }else if(player.gameMode()!=GameType.SURVIVAL||player.getAbilities().mayfly||player.getAbilities().flying)
                    throw new AssertionError("survival carried flight through vanilla restart");
            }
            if(++index==IDS.length){
                done=true;
                System.out.println("COPIMINE_FLIGHT_FIXTURE DONE");
                server.halt(false);
            }
        }catch(Throwable failure){
            failure.printStackTrace();
            done=true;
            server.halt(false);
        }
    }
    private void capture(MinecraftServer server,ServerPlayer player)throws Exception{
        if(index==0){
            if(player.gameMode()!=GameType.SURVIVAL||player.getAbilities().mayfly)throw new AssertionError("baseline not clean survival");
            var item=Artifacts.ITEMS.get("angel_wings");
            player.getInventory().setSelectedItem(new ItemStack(item));
            item.use(player.level(),player,InteractionHand.MAIN_HAND);
        }else if(index==1){
            player.getAbilities().mayfly=true;
            player.getAbilities().flying=true; // fixture control representing a separate grant, not a CopiMine item
        }else player.setGameMode(GameType.CREATIVE);
        if(!player.getAbilities().mayfly)throw new AssertionError("no flight to save");
        ((SavePlayer)server.getPlayerList()).copimine$save(player);
        Path data=server.getWorldPath(LevelResource.PLAYER_DATA_DIR).resolve(profile.id()+".dat");
        if(!Files.isRegularFile(data))throw new AssertionError("missing genuine player save");
        var saved=NbtIo.readCompressed(data,NbtAccounter.create(33_554_432L)).getCompoundOrEmpty("abilities");
        if(!saved.getBooleanOr("mayfly",false)||saved.getBooleanOr("flying",false)!=player.getAbilities().flying)
            throw new AssertionError("captured playerdata lacks expected flight flags");
        Files.copy(data,Path.of("fixture-capture-"+profile.id()+".dat"));
        System.out.printf("COPIMINE_FLIGHT_CAPTURE %s %s mayfly=%b flying=%b%n",
                profile.name(),player.gameMode(),player.getAbilities().mayfly,player.getAbilities().flying);
    }
}

package me.copimine.fabric.brew;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;

public final class MatrixHeadless implements DedicatedServerModInitializer {
    static ServerPlayer connect(MinecraftServer server,String name,BlockPos near) {
        var level=server.overworld();var profile=new com.mojang.authlib.GameProfile(UUID.nameUUIDFromBytes(name.getBytes(java.nio.charset.StandardCharsets.UTF_8)),name);
        var cookie=net.minecraft.server.network.CommonListenerCookie.createInitial(profile,false);
        var p=new ServerPlayer(server,level,profile,cookie.clientInformation());
        var saved=server.getPlayerList().loadPlayerData(new net.minecraft.server.players.NameAndId(profile));
        if(Integer.parseInt(System.getenv("COPIMINE_COLD_BOOT"))>1 && saved.isEmpty())throw new AssertionError("missing disk inventory");
        saved.ifPresent(nbt->p.load(net.minecraft.world.level.storage.TagValueInput.create(
            net.minecraft.util.ProblemReporter.DISCARDING,server.registryAccess(),nbt)));
        var conn=new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
        var channel=new io.netty.channel.embedded.EmbeddedChannel(conn);
        server.getPlayerList().placeNewPlayer(conn,p,cookie);
        p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        p.connection.handleAcceptPlayerLoad(new net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket());
        p.connection.teleport(near.getX()+.5,near.getY()+1,near.getZ()+.5,0,0);
        return p;
    }

    ServerPlayer player;
    public void onInitializeServer(){
        var scene = System.getenv("MATRIX_SCENE");
        DedicatedServerModInitializer scenario = switch(scene){
            case "capacity" -> new CapacityMatrix();
            case "cold" -> new ColdRemaining();
            default -> new FactoryBatchMatrix();
        };
        ServerTickEvents.START_SERVER_TICK.register(server->{
            if (player==null){
                player=connect(server,"FactoryReview",new BlockPos(144,166,144));
                server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),"tick rate 120");
            }
        });
        scenario.onInitializeServer();
        ServerTickEvents.END_SERVER_TICK.register(server->{
            if (FactoryBatchMatrix.done){
                System.out.println("HEADLESS_MATRIX "+scene+" errors="+FactoryBatchMatrix.failed);
                server.halt(false);
            }
        });
    }
}

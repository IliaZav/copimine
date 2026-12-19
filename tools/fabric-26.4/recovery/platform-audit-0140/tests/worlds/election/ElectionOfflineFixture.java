package me.copimine.fabric.test;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.UUID;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ServerboundChatCommandPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;

/** Real Brigadier election commands, durable file, and a cold second Fabric boot. */
public final class ElectionOfflineFixture implements DedicatedServerModInitializer {
    private static final UUID FIRST=UUID.fromString("6b650f21-501d-4c7f-89f3-dd9100226a10");
    private static final UUID SECOND=UUID.fromString("6b650f21-501d-4c7f-89f3-dd9100226a11");
    private static final UUID VOTER=UUID.fromString("6b650f21-501d-4c7f-89f3-dd9100226a12");
    private static final Path FILE=Path.of("config/copimine/election.properties");
    private final List<EmbeddedChannel> pipes=new ArrayList<>();
    private boolean done;
    @Override public void onInitializeServer(){
        if(!Boolean.getBoolean("copimine.test.electionOffline"))throw new IllegalStateException("loopback only");
        ServerTickEvents.END_SERVER_TICK.register(this::test);
    }
    private static void must(boolean condition,String failure){if(!condition)throw new AssertionError(failure);}
    private static Properties state()throws Exception{
        var p=new Properties();
        try(var in=Files.newInputStream(FILE)){p.load(in);}
        return p;
    }
    private ServerPlayer join(MinecraftServer server,UUID id,String name){
        var profile=new GameProfile(id,name);
        var cookie=CommonListenerCookie.createInitial(profile,false);
        var player=new ServerPlayer(server,server.overworld(),profile,cookie.clientInformation());
        var connection=new Connection(PacketFlow.SERVERBOUND);
        pipes.add(new EmbeddedChannel(connection));
        server.getPlayerList().placeNewPlayer(connection,player,cookie);
        return player;
    }
    private void player(ServerPlayer p,String cmd){
        p.connection.handleChatCommand(new ServerboundChatCommandPacket(cmd));
    }
    private void operator(MinecraftServer server,String cmd){
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),cmd);
    }
    private void test(MinecraftServer server){
        if(done||server.getTickCount()<25)return;
        done=true;
        try{
            if(!Boolean.getBoolean("copimine.test.electionOffline.reload")){
                var first=join(server,FIRST,"OfflineProgramA");
                var second=join(server,SECOND,"OfflineProgramB");
                operator(server,"cmelection admin open");
                player(first,"cmelection apply Responsible build program");
                player(second,"cmelection apply Local transport program");
                operator(server,"cmelection admin review");
                var saved=state();
                must("REVIEW".equals(saved.getProperty("phase")),"review not started");
                must(saved.containsKey("app."+FIRST)&&saved.containsKey("app."+SECOND),"applications not persisted");
                System.out.println("ELECTION_OFFLINE_PREPARED bothApplicationsPersisted=true");
                return;
            }
            var restored=state();
            must("REVIEW".equals(restored.getProperty("phase"))
                &&"OfflineProgramA".equals(restored.getProperty("name."+FIRST))
                &&"OfflineProgramB".equals(restored.getProperty("name."+SECOND)),"cold boot did not restore saved applications");
            must(server.getPlayerList().getPlayer(FIRST)==null&&server.getPlayerList().getPlayer(SECOND)==null,"applicants must stay offline");
            operator(server,"cmelection admin approve offlineprograma");
            var approved=state();
            must("Responsible build program".equals(approved.getProperty("cand."+FIRST))
                &&!approved.containsKey("app."+FIRST),"OFFLINE_REVIEW_REJECTED persisted candidate cannot be approved by name");
            operator(server,"cmelection admin reject "+SECOND);
            var rejected=state();
            must("true".equals(rejected.getProperty("reject."+SECOND))
                &&!rejected.containsKey("app."+SECOND),"persisted candidate cannot be rejected by UUID");
            operator(server,"cmelection admin campaign");
            must("CAMPAIGN".equals(state().getProperty("phase")),"review remains blocked after moderating offline applicants");
            operator(server,"cmelection admin debates");
            operator(server,"cmelection admin voting");
            var voter=join(server,VOTER,"LocalVoteCheck");
            var ballot=state();
            String key=ballot.getProperty("cycle")+"-"+ballot.getProperty("round")+"-"+FIRST;
            player(voter,"cmelection ballot "+key);
            must(FIRST.toString().equals(state().getProperty("vote."+VOTER)),"existing ballot for offline candidate stopped working");
            System.out.println("ELECTION_OFFLINE_REVIEW_PASS restart=true byPersistedName=true rejectionByUUID=true campaign=true nativeBallotUnchanged=true");
        }catch(Throwable failure){
            failure.printStackTrace();
            System.err.println("ELECTION_OFFLINE_REVIEW_FAIL "+failure);
        }finally{
            server.halt(false);
        }
    }
}

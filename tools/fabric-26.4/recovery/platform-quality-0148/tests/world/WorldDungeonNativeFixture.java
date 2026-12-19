package me.copimine.fabric.test;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.ReferenceCountUtil;
import java.nio.file.Path;
import java.util.Set;
import java.util.UUID;
import me.copimine.fabric.dungeon.DungeonLayout;
import me.copimine.fabric.dungeon.DungeonModule;
import me.copimine.fabric.dungeon.RuneGate;
import me.copimine.fabric.world.WorldModule;
import me.copimine.fabric.world.WorldSettings;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ServerboundKeepAlivePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;

public final class WorldDungeonNativeFixture implements DedicatedServerModInitializer {
    private static final Path WORLDS=Path.of("config/copimine/worlds.properties");
    private static final Path DUNGEON=Path.of("config/copimine/dungeon.layout");
    private ServerLevel home;
    private ServerPlayer p;
    private EmbeddedChannel connection;
    private int callbacks,phase,at,ground;
    private boolean done;

    @Override public void onInitializeServer() {
        need(Boolean.getBoolean("copimine.test.worldDungeon0148"),"isolated test only");
        ServerTickEvents.END_SERVER_TICK.register(this::tick);
    }

    private void tick(MinecraftServer server) {
        if(done || ++callbacks<25)return;
        try {
            acknowledgeClient();
            need(callbacks<2500,"actual callback watchdog at phase "+phase);
            if(phase==0)world(server);
            else if(phase==1)setupDungeon(server);
            else if(phase==2)openedGate(server);
            else if(phase==3)entryActivated(server);
            else if(phase==4)removedGate(server);
        } catch(Throwable failure) {
            System.err.println("WORLD_DUNGEON_NATIVE_FAIL phase="+phase);
            failure.printStackTrace();
            done=true;
            server.halt(false);
        }
    }

    private void world(MinecraftServer server) throws Exception {
        home=server.overworld();
        var spawn=home.getRespawnData().pos();
        home.getChunk(spawn.getX()>>4,spawn.getZ()>>4);
        ground=home.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING,
                spawn.getX(),spawn.getZ());
        need(ground>home.getMinY(),"test world needs real floor");
        var admin=server.createCommandSourceStack();
        need(run(server,admin,"cmworld border set 1000 confirm")==1,"initial border command");
        var active=home.getWorldBorder();
        double oldX=active.getCenterX(),oldZ=active.getCenterZ();
        need(active.getSize()==2000,"native initial border size");
        int shiftedX=spawn.getX()+900;
        need(run(server,admin,"setworldspawn "+shiftedX+" "+ground+" "+spawn.getZ())==1,"native spawn move");
        need(home.getRespawnData().pos().getX()==shiftedX && active.getCenterX()==oldX,
                "setworldspawn itself must not re-center the border");
        var nether=server.getLevel(Level.NETHER);
        var end=server.getLevel(Level.END);
        need(nether!=null && end!=null,"native dimensions loaded");
        var netherBorder=nether.getWorldBorder();
        var endBorder=end.getWorldBorder();
        need(netherBorder!=active && endBorder!=active,"vanilla border states must be independent");
        double netherBefore=netherBorder.getSize(),endBefore=endBorder.getSize();
        double netherX=netherBorder.getCenterX(),netherZ=netherBorder.getCenterZ();
        double endX=endBorder.getCenterX(),endZ=endBorder.getCenterZ();
        need(run(server,admin,"cmworld nether open")==1 && WorldSettings.load(WORLDS).nether(),
                "operator dimension edit should persist");
        need(active.getCenterX()==oldX && active.getCenterZ()==oldZ && active.getSize()==2000,
                "WORLD_BORDER_RED_NETHER_TOGGLE_MOVED_ACTUAL_BORDER expected="+oldX+" seen="+active.getCenterX());
        WorldModule.openEnd(server);
        need(WorldSettings.load(WORLDS).end() && active.getCenterX()==oldX && active.getSize()==2000,
                "official open should leave border invariant");

        connect(server);
        acknowledgeClient();
        move(oldX-350,ground,oldZ+.25);
        need(active.isWithinBounds(p.position()),"ordinary player starts on the existing managed border's safe side");
        need(run(server,p.createCommandSourceStack(),"cmworld status")<=0
                && run(server,p.createCommandSourceStack(),"cmdungeon list")<=0,"non-op unexpectedly granted admin command");
        need(run(server,admin,"cmworld border apply")<=0 && active.getCenterX()==oldX
                && active.getSize()==2000,"unconfirmed same-size recenter should leave live border unchanged");
        need(run(server,admin,"cmworld border set 1200")<=0 && active.getCenterX()==oldX
                && active.getSize()==2000 && WorldSettings.load(WORLDS).radius()==1000,
                "unconfirmed expansion can still exclude user");
        need(run(server,admin,"cmworld border set 1200 confirm")==1 && active.getCenterX()==shiftedX+.5
                && active.getSize()==2400 && WorldSettings.load(WORLDS).radius()==1200,
                "confirmed recenter must be applied and saved");
        need(active.isWithinBounds(p.position()) && p.getX()>oldX,"native eviction landed inside new border near spawn");
        need(netherBorder.getSize()==netherBefore && endBorder.getSize()==endBefore &&
                netherBorder.getCenterX()==netherX && netherBorder.getCenterZ()==netherZ &&
                endBorder.getCenterX()==endX && endBorder.getCenterZ()==endZ,
                "separate dimension borders changed");
        need(run(server,admin,"cmworld nether close")==1,"empty accessible Nether close failed");
        need(!p.teleportTo(nether,.5,64,.5,Set.of(),0,0,true) && p.level()==home,
                "normal native transition allowed a closed dimension");
        need(run(server,admin,"cmworld nether open")==1,"reopen should transition");
        // A real player transition followed by the operator's evacuation confirmation.
        need(p.teleportTo(nether,.5,74,.5,Set.of(),0,0,true) && p.level()==nether,
                "opening did not restore vanilla transition");
        acknowledgeClient();
        p.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
        need(run(server,admin,"cmworld nether close")<=0 && WorldModule.netherOpen() && p.level()==nether,
                "occupied dimension close requires confirmation");
        need(run(server,admin,"cmworld nether close confirm")==1 && !WorldSettings.load(WORLDS).nether(),
                "occupied dimension close with confirmation did not persist");
        System.out.println("WORLD_NATIVE_BORDER_PASS independentDimensions=true recenterDenied=true expansionDenied=true confirmedEviction=true");
        phase=1;at=callbacks;
    }

    private void setupDungeon(MinecraftServer server) {
        if(p.level()!=home || p.isChangingDimension()) {
            p.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
            need(callbacks-at<300,"dimension evacuation did not land back in Overworld");return;
        }
        need(!WorldModule.netherOpen(),"occupied close state reverted");
        System.out.println("WORLD_NATIVE_TRANSITION_PASS ordinaryDeniedWhenClosed=true openTransition=true occupiedCloseProtected=true returnedHome=true");
        home.getChunk(0,0);
        // Actual native gate manager in a disposable 3x2 clear opening. Authoritative requests go through Brigadier.
        pos(server,5,ground,4,true);
        pos(server,6,ground+2,4,false);
        need(admin(server,"cmdungeon gate set qa_gate")==1,"create actual gate");
        move(5.5,ground,4.5);
        need(admin(server,"cmdungeon gate close qa_gate")<=0,"gate must refuse to close through a real entity");
        move(2.5,ground,2.5);
        need(admin(server,"cmdungeon gate close qa_gate")==1,"close now-clear gate");
        pos(server,1,ground,4,true);
        pos(server,3,ground+2,4,false);
        need(admin(server,"cmdungeon entry set qa_gate")==1,"create same-name native entry trigger");
        pos(server,7,ground,0,true);
        pos(server,7,ground,0,false);
        need(admin(server,"cmdungeon region set qa_region")==1,"create protected region");
        var guarded=new BlockPos(7,ground,0);
        var free=new BlockPos(8,ground,0);
        need(DungeonModule.protectedBlock(home,guarded) && !DungeonModule.protectedBlock(home,free),"region footprint wrong");
        need(!PlayerBlockBreakEvents.BEFORE.invoker().beforeBlockBreak(home,p,guarded,Blocks.STONE.defaultBlockState(),null)
                && PlayerBlockBreakEvents.BEFORE.invoker().beforeBlockBreak(home,p,free,Blocks.STONE.defaultBlockState(),null),
                "ordinary block break callback didn't respect region boundary");
        move(2.5,ground,2.5);
        phase=2;at=callbacks;
    }

    private void openedGate(MinecraftServer server) {
        need(callbacks-at<105,"real panels did not finish closing");
        move(2.5,ground,2.5);
        if(panels()!=6)return;
        need(admin(server,"cmdungeon gate open qa_gate")==1,"open real closed gate");
        move(2.5,ground,4.5);
        phase=3;at=callbacks;
    }

    private boolean witnessedEmpty;
    private void entryActivated(MinecraftServer server) {
        need(callbacks-at<150,"a real entrant wasn't reconciled after gate opening");
        move(2.5,ground,4.5);
        if(panels()==0)witnessedEmpty=true;
        if(!witnessedEmpty||panels()!=6)return;
        need(admin(server,"cmdungeon gate remove qa_gate")<=0,"remove must refuse a closed physical gate");
        need(admin(server,"cmdungeon gate open qa_gate")==1,"authorized reopening");
        phase=4;at=callbacks;
    }

    private void removedGate(MinecraftServer server) throws Exception {
        need(callbacks-at<145,"open panel cleanup did not complete");
        move(2.5,ground,4.5);
        if(callbacks-at<25||panels()!=0)return;
        need(!DungeonLayout.load(DUNGEON).find(DungeonLayout.Kind.GATE,"qa_gate").enabled(),
                "desired open state disk mismatch");
        need(admin(server,"cmdungeon gate remove qa_gate")==1,"open gate removal should succeed");
        need(DungeonLayout.load(DUNGEON).find(DungeonLayout.Kind.GATE,"qa_gate")==null && panels()==0,
                "remove left persisted gate or panels");
        System.out.println("DUNGEON_NATIVE_INTERACTION_PASS gateObstruction=true realPanels=6 lateEntry=true safeRemove=true regionBoundary=true permissions=true");
        System.out.println("WORLD_DUNGEON_NATIVE_PASS");
        done=true;
        server.halt(false);
    }

    private void acknowledgeClient() {
        if(connection==null)return;
        Object packet;
        while((packet=connection.readOutbound())!=null) {
            if(packet instanceof ClientboundKeepAlivePacket keepalive)
                p.connection.handleKeepAlive(new ServerboundKeepAlivePacket(keepalive.getId()));
            if(packet instanceof ClientboundPlayerPositionPacket teleport)
                p.connection.handleAcceptTeleportPacket(new ServerboundAcceptTeleportationPacket(teleport.id(),
                        p.getX(),p.getY(),p.getZ(),p.getYRot(),p.getXRot()));
            ReferenceCountUtil.release(packet);
        }
    }

    private void connect(MinecraftServer s) {
        var profile=new GameProfile(UUID.randomUUID(),"WorldDungeonQA");
        var cookie=CommonListenerCookie.createInitial(profile,false);
        p=new ServerPlayer(s,home,profile,cookie.clientInformation());
        var con=new Connection(PacketFlow.SERVERBOUND);
        connection=new EmbeddedChannel(con);
        s.getPlayerList().placeNewPlayer(con,p,cookie);
        p.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
        p.setGameMode(GameType.SURVIVAL);
    }
    private void pos(MinecraftServer s,int x,int y,int z,boolean first) {
        move(x+.5,y,z+.5);
        need(admin(s,first?"cmdungeon pos1":"cmdungeon pos2")==1,"native wand endpoint command");
    }
    private int panels() {
        int count=0;
        for(int x=5;x<=6;x++)for(int y=ground;y<=ground+2;y++)
            if(home.getBlockState(new BlockPos(x,y,4)).is(RuneGate.PANEL))count++;
        return count;
    }
    private void move(double x,double y,double z) {
        p.snapTo(x,y,z,0,0);p.setDeltaMovement(0,0,0);p.fallDistance=0;p.setOnGround(true);
    }
    private int admin(MinecraftServer s,String cmd){return run(s,s.createCommandSourceStack().withEntity(p),cmd);}
    private static int run(MinecraftServer s,CommandSourceStack source,String cmd) {
        int[] received={0};
        s.getCommands().performPrefixedCommand(source.withCallback((success,value)->received[0]=value),cmd);
        return received[0];
    }
    private static void need(boolean yes,String message){if(!yes)throw new AssertionError(message);}
}

package me.copimine.fabric.test;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.ReferenceCountUtil;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import me.copimine.fabric.platform.PlayerHubWire;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.impl.networking.RegistrationPayload;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.AABB;
import me.copimine.fabric.platform.PlatformBlocks;
import net.minecraft.world.level.storage.LevelData;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.permissions.LevelBasedPermissionSet;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.GameType;
import static me.copimine.fabric.platform.PlayerHubWire.*;

public final class HubFixture implements DedicatedServerModInitializer {
    private record Peer(ServerPlayer player, EmbeddedChannel wire, List<State> frames) {
        void send(UUID key, Operation op) { player.connection.handleCustomPayload(new ServerboundCustomPayloadPacket(new Request(key, op))); }
        void capture() {
            Object b;
            while ((b = wire.readOutbound()) != null) {
                if (b instanceof ClientboundCustomPayloadPacket p && p.payload() instanceof State s) frames.add(s);
                ReferenceCountUtil.release(b);
            }
        }
        State latest() { return frames.getLast(); }
        void ground() { if (!player.isSpectator()) player.setOnGround(true); }
    }
    private Peer a,b,old;
    private int step, elapsed;
    private UUID first, second, beforeReconnect;
    private boolean finished;
    private CommandDispatcher<CommandSourceStack> dispatched;

    @Override public void onInitializeServer() {
        if (!Boolean.getBoolean("copimine.command.surface.fixture")) throw new IllegalStateException("Fixture only");
        CommandRegistrationCallback.EVENT.register((d,r,e)->dispatched=d);
        ServerTickEvents.END_SERVER_TICK.register(this::tick);
    }

    private Peer join(MinecraftServer server,String name,String id, boolean knowsChannel) {
        var profile=new GameProfile(UUID.fromString(id),name);
        var cookie=CommonListenerCookie.createInitial(profile,false);
        var player=new ServerPlayer(server,server.overworld(),profile,cookie.clientInformation());
        var connection=new Connection(PacketFlow.SERVERBOUND);
        var peer=new Peer(player, new EmbeddedChannel(connection),new ArrayList<>());
        server.getPlayerList().placeNewPlayer(connection,player,cookie);
        player.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
        if(knowsChannel)player.connection.handleCustomPayload(new ServerboundCustomPayloadPacket(
            new RegistrationPayload(RegistrationPayload.REGISTER,List.of(State.ID.id()))));
        return peer;
    }

    private void tick(MinecraftServer s) {
        if (finished) return;
        try {
            if(a!=null){a.player.connection.tick();a.capture();a.ground();must(!a.player.hasDisconnected(),"fixture peer A disconnected");}
            if(b!=null){b.player.connection.tick();b.capture();b.ground();must(!b.player.hasDisconnected(),"fixture peer B disconnected");}
            if(++elapsed>(step==0?100:75))throw new AssertionError("Stage timed out: "+step+" frames="+(a==null?"none":a.frames)+" b="+(b==null?"none":b.frames));
            // Avoid competing with the simulated vanilla movement inputs while keeping real server tick/callbacks.
            if(step!=0&&elapsed<8)return;
            switch(step){
                case 0 -> {
                    var world=s.overworld();
                    for(int i=-2;i<=20;i++) for(int j=-2;j<=18;j++)
                        world.setBlockAndUpdate(new BlockPos(i,69,j),Blocks.STONE.defaultBlockState());
                    world.setRespawnData(LevelData.RespawnData.of(world.dimension(),new BlockPos(0,70,0),0,0));
                    a=join(s,"HubAaron","10215798-fd2d-49a7-b97b-0b2b81524811", true);
                    b=join(s,"HubBella","10215798-fd2d-49a7-b97b-0b2b81524812", true);
                    old=join(s,"HubLegacy","10215798-fd2d-49a7-b97b-0b2b81524813", false);
                    for(var root:List.of("spawn","sit","stand","cmmap","cmartifacts","cmriftreturn")) {
                        var node=dispatched.getRoot().getChild(root);
                        must(node!=null&&!node.canUse(a.player.createCommandSourceStack()),"public custom command "+root);
                        must(node.canUse(a.player.createCommandSourceStack().withPermission(LevelBasedPermissionSet.ADMIN)),"fallback missing "+root);
                    }
                    must(dispatched.getRoot().getChild("help").canUse(a.player.createCommandSourceStack()),"vanilla help changed");
                    a.player.setPos(2.5,70,2.5);
                    b.player.setPos(8.5,70,2.5);
                    a.capture(); b.capture(); a.ground(); b.ground();
                    a.send(OPEN,Operation.OPEN); b.send(OPEN,Operation.OPEN); old.send(OPEN,Operation.OPEN);
                    next();
                }
                case 1 -> {
                    old.capture();
                    if(a.frames.isEmpty()||b.frames.isEmpty())return;
                    must(old.frames.isEmpty(),"unsupported client received unknown state");
                    var aState=a.latest(); var bState=b.latest();
                    must(aState.notice()==Notice.READY && aState.has(SPAWN) && !aState.has(ECHO),"idle flags "+aState);
                    must(!aState.session().equals(bState.session()),"same nonce");
                    first=aState.session();
                    a.player.setOnGround(true);
                    a.send(first,Operation.SIT);
                    b.send(first,Operation.SPAWN);
                    next();
                }
                case 2 -> {
                    must(b.frames.size()==1,"foreign token permitted");
                    if(a.frames.size()<2)return;
                    must(a.latest().notice()==Notice.SAT && a.latest().has(STAND),"native sit result "+a.latest());
                    must(a.player.getPose()==Pose.SITTING,"actual authoritative sitting pose: "+a.player.position());
                    second=a.latest().session();
                    a.send(first,Operation.STAND);
                    next();
                }
                case 3 -> {
                    must(a.frames.size()==2 && a.player.getPose()==Pose.SITTING,"replay changed seat");
                    a.send(second,Operation.STAND);
                    next();
                }
                case 4 -> {
                    if(a.frames.size()<3)return;
                    must(a.latest().notice()==Notice.STOOD && a.player.getPose()!=Pose.SITTING,"native stand result");
                    a.player.setOnGround(true);
                    a.send(a.latest().session(),Operation.SIT);
                    next();
                }
                case 5 -> {
                    if(a.frames.size()<4)return;
                    must(a.player.getPose()==Pose.SITTING,"second actual sitting");
                    a.player.setShiftKeyDown(true);
                    next();
                }
                case 6 -> {
                    must(a.player.getPose()!=Pose.SITTING,"Shift did not restore pose");
                    a.player.setShiftKeyDown(false);
                    var origin=s.overworld().getRespawnData().pos();
                    a.player.setPos(origin.getX()+15.5,origin.getY(),origin.getZ()+13.5);
                    a.capture();a.ground();
                    must(a.player.getX()-origin.getX()>12,"spawn precondition");
                    a.send(a.latest().session(),Operation.SPAWN);
                    next();
                }
                case 7 -> {
                    if(a.frames.size()<5)return;
                    var origin=s.overworld().getRespawnData().pos();
                    must(a.latest().notice()==Notice.SPAWNED&&Math.abs(a.player.getX()-origin.getX()-.5)<.2
                          &&Math.abs(a.player.getZ()-origin.getZ()-.5)<.2,"actual spawn position");
                    a.send(a.latest().session(),Operation.ECHO);
                    next();
                }
                case 8 -> {
                    if(a.frames.size()<6)return;
                    must(a.latest().notice()==Notice.UNAVAILABLE&&!a.latest().has(ECHO),"nonparticipant Echo accepted");
                    b.player.setGameMode(GameType.SPECTATOR);
                    b.send(b.latest().session(),Operation.SPAWN);
                    next();
                }
                case 9 -> {
                    if(b.frames.size()<2)return;
                    must(b.latest().notice()==Notice.UNAVAILABLE&&!b.latest().has(SPAWN), "spectator could spawn via menu");
                    beforeReconnect=a.latest().session();
                    var id = a.player.getUUID().toString();
                    s.getPlayerList().remove(a.player);
                    a.wire.finishAndReleaseAll();
                    a=join(s,"HubAaron",id,true);
                    a.send(beforeReconnect,Operation.SPAWN);
                    next();
                }
                case 10 -> {
                    must(a.frames.isEmpty(),"previous connection session accepted");
                    a.send(OPEN,Operation.OPEN);
                    next();
                }
                case 11 -> {
                    if(a.frames.isEmpty())return;
                    must(a.latest().notice()==Notice.READY&&!a.latest().session().equals(beforeReconnect),"fresh connection can't use menu");
                    must(supply(s,a.player),"inventory-only operator block route missing or dropped an item");
                    var end=s.getLevel(net.minecraft.world.level.Level.END);
                    must(end!=null && me.copimine.fabric.world.WorldModule.locked(end),"default End must be locked in this isolated test");
                    s.overworld().setRespawnData(LevelData.RespawnData.of(end.dimension(),new BlockPos(0,80,0),0,0));
                    a.send(a.latest().session(),Operation.SPAWN);
                    next();
                }
                case 12 -> {
                    if(a.frames.size()<2)return;
                    must(a.latest().notice()==Notice.UNAVAILABLE&&!a.latest().has(SPAWN)&&a.player.level()==s.overworld(),"locked configured spawn leaked across dimensions");
                    System.out.println("PLAYER_HUB_NATIVE_PASS actions=5 foreignDenied=1 replayDenied=1 spectatorDenied=1 legacySilent=1 reconnectDenied=1 vanillaUnchanged=1 operatorSupply=3 fullInventoryNoDrop=1 lockedSpawnDenied=1");
                    finished=true;s.halt(false);
                }
            }
        }catch(Throwable failure){failure.printStackTrace();System.err.println("PLAYER_HUB_NATIVE_FAIL");finished=true;s.halt(false);}
    }

    private boolean supply(MinecraftServer s,ServerPlayer p){
        var operator=p.createCommandSourceStack().withPermission(LevelBasedPermissionSet.ADMIN);
        var supply=dispatched.getRoot().getChild("cmblocks").getChild("supply");
        must(supply!=null && !dispatched.getRoot().getChild("cmblocks").canUse(p.createCommandSourceStack()) && supply.canUse(operator),"supply permission path");
        for(String id:List.of("bank_terminal","election_tribune","artifact_shop_counter")){
            var item=PlatformBlocks.item(id);must(item!=null,"block registry missing: "+id);
            s.getCommands().performPrefixedCommand(operator,"cmblocks supply "+id);
            must(p.getInventory().countItem(item)==1,"expected one block: "+id);
        }
        var p0=p.position();var box=new AABB(p0.x-4,p0.y-4,p0.z-4,p0.x+4,p0.y+4,p0.z+4);
        for(int i=0;i<36;i++)p.getInventory().setItem(i,new ItemStack(Items.STONE,64));
        int before=s.overworld().getEntitiesOfClass(ItemEntity.class,box).size();
        s.getCommands().performPrefixedCommand(operator,"cmblocks supply artifact_shop_counter");
        return before==s.overworld().getEntitiesOfClass(ItemEntity.class,box).size() && p.getInventory().countItem(PlatformBlocks.item("artifact_shop_counter"))==0;
    }

    private void next(){elapsed=0;step++;System.out.println("PLAYER_HUB_STEP "+step);}
    private void must(boolean v,String m){if(!v)throw new AssertionError(step+" "+m);}
}

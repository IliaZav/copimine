package me.copimine.fabric.platform;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import me.copimine.fabric.Panel;
import me.copimine.fabric.PlayerMenu;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.impl.networking.RegistrationPayload;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.LevelData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Test-only: the cloned terrain actually retains the live route; no financial operation. */
public final class ServiceRouteFixture implements DedicatedServerModInitializer {
    private static final UUID ID=UUID.fromString("5b9ef402-a7bc-4fa0-a96f-3508abc2043f");
    private static final Path FILE=Path.of("config/copimine/service-layout.plan");
    private static final String PLAN="""
        schema=1
        id=fixture-service-row
        mode=apply
        dimension=minecraft:overworld
        bank=-4,64,20
        shop=-3,64,20
        tribune=-2,64,20
        """;
    private static final int[][] ROUTE={{0,64,0},{1,64,0},{1,64,1},{1,64,2},{1,64,3},{1,63,4},{1,63,5},{1,63,6},{1,63,7},{1,63,8},{1,63,9},{1,63,10},{1,63,11},{0,63,11},{-1,63,11},{-2,63,11},{-2,63,12},{-2,63,13},{-2,63,14},{-3,63,14},{-3,63,15},{-3,64,16},{-3,64,17},{-3,64,18},{-3,64,19}};
    private static final List<BlockPos> TARGET=List.of(new BlockPos(-4,64,20),new BlockPos(-3,64,20),new BlockPos(-2,64,20));
    private static final List<PlayerMenu.Service> SERVICES=List.of(PlayerMenu.Service.BANK,PlayerMenu.Service.SHOP,PlayerMenu.Service.ELECTION);
    @Override public void onInitializeServer(){
        if(!Boolean.getBoolean("copimine.test.serviceLayout"))throw new IllegalStateException("test-only module");
        if("reopen".equals(System.getProperty("copimine.test.layoutMode"))){
            net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(server->{
                if(server.getTickCount()==10)run(server);
            });
        }else ServerLifecycleEvents.SERVER_STARTED.register(this::run);
    }
    private static void must(boolean condition,String message){if(!condition)throw new AssertionError(message);}
    private static void apply(MinecraftServer server)throws ReflectiveOperationException{
        var method=Class.forName("me.copimine.fabric.platform.ServiceLayoutModule").getDeclaredMethod("attach",MinecraftServer.class);
        method.setAccessible(true);method.invoke(null,server);
    }
    @SuppressWarnings("unchecked") private static Map<String,Object> status()throws ReflectiveOperationException {
        var method=Class.forName("me.copimine.fabric.platform.ServiceLayoutModule").getDeclaredMethod("snapshot");
        method.setAccessible(true);return (Map<String,Object>)method.invoke(null);
    }
    private void run(MinecraftServer server){
        String mode=System.getProperty("copimine.test.layoutMode","green");
        try{
            var world=server.overworld();world.getChunk(-1,0);world.getChunk(-1,1);world.getChunk(0,0);
            must(Files.isRegularFile(Path.of("isolated-layout-fixture.marker")),"isolated marker required");
            server.setRespawnData(LevelData.RespawnData.of(Level.END,new BlockPos(0,80,0),0,0));
            must(server.getRespawnData().dimension()==Level.END,"usual live global respawn points into the End");
            if(mode.equals("green")){
                must(TARGET.stream().allMatch(pos->world.getBlockState(pos).is(Blocks.AIR)&&world.getBlockState(pos.below()).is(Blocks.GRASS_BLOCK)),"exact starting ternary states");
                // Test-only obstruction. Proposed apply must inspect all cells before changing even one.
                world.setBlockAndUpdate(TARGET.get(1),Blocks.STONE.defaultBlockState());
                Files.writeString(FILE,PLAN);apply(server);
                must(world.getBlockState(TARGET.get(0)).is(Blocks.AIR)&&world.getBlockState(TARGET.get(1)).is(Blocks.STONE)
                    &&world.getBlockState(TARGET.get(2)).is(Blocks.AIR),"blocked batch overwrote terrain or installed partially");
                world.setBlockAndUpdate(TARGET.get(1),Blocks.AIR.defaultBlockState());
                Files.writeString(FILE,PLAN.replace("mode=apply","mode=check"));apply(server);
                must("ready".equals(status().get("state"))&&TARGET.stream().allMatch(pos->world.getBlockState(pos).is(Blocks.AIR)),"check-only wrote blocks");
                Files.writeString(FILE,PLAN);apply(server);apply(server);
                must("placed".equals(status().get("state"))&&Integer.valueOf(3).equals(status().get("present")),"three-point install/readback");
                must(Files.isRegularFile(FILE.resolveSibling("service-layout-fixture-service-row.done")),"receipt persisted");
            }
            if(mode.equals("reopen"))must("placed".equals(status().get("state"))&&Integer.valueOf(3).equals(status().get("present")),
                "real SERVER_STARTED must recognize all three persisted blocks without replacing them");
            var profile=new GameProfile(ID,"RouteFixture");var cookie=CommonListenerCookie.createInitial(profile,false);
            var player=new ServerPlayer(server,world,profile,cookie.clientInformation());var c=new Connection(PacketFlow.SERVERBOUND);
            new EmbeddedChannel(c);server.getPlayerList().placeNewPlayer(c,player,cookie);
            player.setGameMode(GameType.SURVIVAL);
            player.connection.handleCustomPayload(new ServerboundCustomPayloadPacket(new RegistrationPayload(RegistrationPayload.REGISTER,List.of(
                Panel.ID.id(),Panel.Menu.ID.id(),PlayerMenu.Grant.ID.id()))));
            player.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
            must(!server.getPlayerList().isOp(player.nameAndId()),"the ordinary route test must not be OP");
            if(mode.equals("baseline")){
                must(!PlatformServicesModule.canGoToSpawn(player)&&TARGET.stream().allMatch(pos->world.getBlockState(pos).is(Blocks.AIR)),"expected old failure");
                System.out.println("SERVICE_LAYOUT_BASELINE_RED lockedEndHomeUnavailable=true physicalStationsAbsent=true");
                finish(server);return;
            }
            must(PlatformServicesModule.goToSpawn(player)&&player.level()==world,"normal hub spawn fallback must return into Overworld");
            must(player.blockPosition().equals(new BlockPos(0,64,0)),"exact measured landing, got "+player.blockPosition());
            for(int[] step:ROUTE){
                var pos=new BlockPos(step[0],step[1],step[2]); var center=Vec3.atBottomCenterOf(pos);
                must(world.getBlockState(pos.below()).isFaceSturdy(world,pos.below(),Direction.UP),"real floor "+pos);
                player.snapTo(center.x,center.y,center.z,0,0);
                must(world.noCollision(player,new AABB(center.x-.3,center.y,center.z-.3,center.x+.3,center.y+1.8,center.z+.3)),"blocked body along real path "+pos);
            }
            for(int i=0;i<3;i++){
                var pos=TARGET.get(i);must(world.mayInteract(player,pos)&&player.getMainHandItem().isEmpty(),"ordinary access outside the spawn zone");
                var hit=new BlockHitResult(Vec3.atCenterOf(pos),Direction.NORTH,pos,false);
                var click=player.gameMode.useItemOn(player,world,player.getMainHandItem(),InteractionHand.MAIN_HAND,hit);
                must(click.consumesAction()&&pos.equals(PlayerMenu.anchor(player,SERVICES.get(i))),"did not open real native "+SERVICES.get(i));
            }
            must(!player.gameMode.destroyBlock(TARGET.get(0))&&world.getBlockState(TARGET.get(0)).is(PlatformBlocks.BANK),"ordinary player could break a managed service");
            must(Integer.valueOf(3).equals(status().get("present")),"layout lost a registered block");
            System.out.printf("SERVICE_LAYOUT_NATIVE_PASS mode=%s clearRoute=24 nativePanels=3 noOperator=true breakDenied=true lockedEndFallback=true noTransactions=true%n",mode);
        }catch(Throwable failure){System.err.println("SERVICE_LAYOUT_NATIVE_FAIL: "+failure.getMessage());failure.printStackTrace();}
        finish(server);
    }
    private static void finish(MinecraftServer server){
        // Clear our simulated global-spawn condition before the independent skin fixture.
        server.setRespawnData(LevelData.RespawnData.of(Level.OVERWORLD,new BlockPos(0,64,0),0,0));
        if(!Boolean.getBoolean("copimine.test.skinRoster"))server.halt(false);
    }
}

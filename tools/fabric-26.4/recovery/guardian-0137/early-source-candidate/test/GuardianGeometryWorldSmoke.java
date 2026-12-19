package me.copimine.fabric.event;

import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.BitSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import com.mojang.authlib.GameProfile;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestServer;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.minecraft.world.phys.Vec3;

public final class GuardianGeometryWorldSmoke {
    static void check(boolean yes, String message) {
        if (!yes) throw new AssertionError(message);
    }
    static ServerPlayer body(GameTestServer server, ServerLevel world, String name, int order, double x, double z) throws Exception {
        var p = new ServerPlayer(server,world,new GameProfile(new UUID(0,order),name),ClientInformation.createDefault());
        // GameTest defaults to Creative. Unconnected fixture bodies have no mode-change connection.
        var mode = ServerPlayerGameMode.class.getDeclaredMethod("setGameModeForPlayer",GameType.class,GameType.class);
        mode.setAccessible(true);
        mode.invoke(p.gameMode,GameType.SURVIVAL,null);
        p.setPos(x,80,z);
        return p;
    }
    static boolean travel(Method method, ServerLevel world, InfernoGeometry.Grid grid, int a, int b) {
        try {
            return (boolean)method.invoke(null,world,grid,a,b);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
    static void run(GameTestServer server) throws Exception {
        var world = server.overworld();
        world.getChunk(0,0);
        for (int x=4;x<=13;x++) for (int z=5;z<=10;z++) for (int y=79;y<=82;y++)
            world.setBlockAndUpdate(new BlockPos(x,y,z),(y==79 ? Blocks.STONE : Blocks.AIR).defaultBlockState());
        var bounds = new ArenaConfig(world.dimension().identifier().toString(),8.5,80,8.5,16,8.5,80,8.5);
        var pane = new BlockPos(10,80,8);
        world.setBlockAndUpdate(pane,Blocks.GLASS_PANE.defaultBlockState());
        var from = new Vec3(9.71,80.8,8.5);
        var to = from.add(.55,0,0);
        check(WaveFourFlight.first(world,bounds,from,to,List.of(),null).kind()==WaveFourFlight.Kind.BLOCK,
                "same flight step reaches the real thin pane");
        var near = body(server,world,"FixtureNear",9,10.12,9.019);
        var far = body(server,world,"FixtureFar",1,10.96,8.5);
        var contact = WaveFourFlight.first(world,bounds,from,to,List.of(far,near),null);
        check(contact.kind()==WaveFourFlight.Kind.PLAYER && contact.player()==near, "grazing near body first");
        var behind = body(server,world,"FixtureBehind",2,10.86,8.5);
        var blocked = WaveFourFlight.first(world,bounds,new Vec3(10.03,80.8,8.5),new Vec3(10.58,80.8,8.5),List.of(behind),null);
        check(blocked.kind()==WaveFourFlight.Kind.BLOCK, "player behind pane unreachable");
        world.setBlockAndUpdate(pane,Blocks.AIR.defaultBlockState());
        near.setPos(10.1,80,8.5);
        far.setPos(10.31,80,8.5);
        contact = WaveFourFlight.first(world,bounds,new Vec3(9.49,80.8,8.5),new Vec3(10.04,80.8,8.5),List.of(far,near),null);
        check(contact.kind()==WaveFourFlight.Kind.PLAYER && contact.player()==near, "reversed roster");
        var oldTip=blocked.at();
        var lane=GuardianLane.lock(new Vec3(9.71,80.8,8.5),new Vec3(.55,0,0),oldTip);
        check(lane!=null && lane.step(from).equals(oldTip), "removed real pane cannot extend warning");
        int[] heights=new int[6];
        Arrays.fill(heights,80*16);
        Method step = InfernoController.class.getDeclaredMethod("travel",ServerLevel.class,InfernoGeometry.Grid.class,int.class,int.class);
        step.setAccessible(true);
        var grid=InfernoGeometry.grid(5,6,6,1,7,6,14,30,30,heights,(a,b)->true);
        var safe=new BitSet();
        safe.set(5);
        var routes=InfernoGeometry.walk(grid,safe,false);
        check(GuardianEscape.reachable(routes,0,i->true,(a,b)->travel(step,world,grid,a,b)), "native clear route");
        world.setBlockAndUpdate(new BlockPos(7,80,6),Blocks.STONE.defaultBlockState());
        check(!GuardianEscape.reachable(routes,0,i->true,(a,b)->travel(step,world,grid,a,b)), "real new block vetoes harm");
        System.out.println("GUARDIAN_GEOMETRY_WORLD_PASS pane contact order / frozen range / newly closed fire-floor egress");
    }
    public static void main(String[] args) throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var storage = LevelStorageSource.createDefault(Path.of(args[0])).createAccess("guardian-geometry");
        MinecraftServer.spin(thread -> {
            var server = GameTestServer.create(thread,storage,ServerPacksSource.createVanillaTrustedRepository(),Optional.empty(),false,1);
            server.execute(() -> {
                try { run(server); System.exit(0); }
                catch (Throwable t) { t.printStackTrace(); System.exit(2); }
            });
            return server;
        });
    }
}

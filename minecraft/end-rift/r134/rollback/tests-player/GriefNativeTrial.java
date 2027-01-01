package me.copimine.fabric.trial;
import java.nio.file.*;
import java.util.*;
import me.copimine.fabric.moderation.GriefRollbackEngine;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ServerExplosion;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.item.ItemEntity;

public final class GriefNativeTrial implements DedicatedServerModInitializer {
    boolean ran;
    List<String> failed=new ArrayList<>();
    static final BlockState AIR=Blocks.AIR.defaultBlockState(), OAK=Blocks.OAK_PLANKS.defaultBlockState();
    static final String ACTOR="fixture-builder";
    @Override public void onInitializeServer() {
        ServerTickEvents.END_SERVER_TICK.register(s->{
            if (ran || s.getTickCount()<25) return;
            ran=true;
            try {
                if (!"127.0.0.1".equals(s.getLocalIp()) || !Files.exists(Path.of("loopback-fixture.marker"))) throw new AssertionError("isolated only");
                ServerLevel l=s.overworld();
                for(int x=-2;x<=4;x++)for(int z=-2;z<=3;z++)l.getChunk(x,z);
                test("NATIVE_CASCADE",()->nativeCascade(s,l));
                test("AUTO_SPLIT_AND_IDEMPOTENCE",()->autoSplit(s,l));
                test("MAINTENANCE_HISTORY",()->maintenance(s,l));
                test("NO_DROPS_ON_ROLLBACK",()->noDrops(s,l));
                test("PLAYER_DOOR_AND_BREAK",()->nativePlayer(s,l));
                System.out.println("GRIEF_R134_"+(failed.isEmpty()?"PASS":"FAIL")+" cases="+failed);
            } catch(Throwable t){t.printStackTrace();System.out.println("GRIEF_R134_FAIL_FATAL");}
            finally{s.halt(false);}
        });
    }
    interface Probe {void run()throws Exception;}
    void test(String key,Probe probe){try{probe.run();System.out.println("GRIEF_CASE_PASS "+key);}
        catch(Throwable x){failed.add(key);System.out.println("GRIEF_CASE_FAIL "+key+" "+x);x.printStackTrace();}}
    static void req(boolean b,String m){if(!b)throw new AssertionError(m);}
    static void put(ServerLevel l,BlockPos p,BlockState s){l.setBlock(p,s,Block.UPDATE_CLIENTS|Block.UPDATE_SKIP_ALL_SIDEEFFECTS);}
    static void clear(ServerLevel l,BlockPos b){
        for(int x=-2;x<=5;x++)for(int z=-2;z<=5;z++)for(int y=-2;y<=4;y++)
            put(l,b.offset(x,y,z),y==-1?Blocks.STONE.defaultBlockState():AIR);
    }
    static void event(ServerLevel l,BlockPos p,long time,String action,BlockState before,BlockState after,String tool,String nbt){
        GriefRollbackEngine.recordDirectAtTime(l,p,time,ACTOR,ACTOR,action,before,after,tool,nbt);
    }
    static GriefRollbackEngine.ZoneAnalysis inspect(ServerLevel l,BlockPos b,long at) {
        return GriefRollbackEngine.analyzeZone(l,b.offset(-2,-2,-2),b.offset(5,4,5),"",GriefRollbackEngine.Mode.ALL,at,b);
    }
    static GriefRollbackEngine.RollbackResult rollback(MinecraftServer s,ServerLevel l,BlockPos b,long at) {
        return GriefRollbackEngine.rollbackZoneToTime(s,null,"FixtureAdmin",l,b.offset(-2,-2,-2),b.offset(5,4,5),"",GriefRollbackEngine.Mode.ALL,at);
    }
    void nativeCascade(MinecraftServer s,ServerLevel l)throws Exception{
        BlockPos b=new BlockPos(12,82,12); clear(l,b);
        BlockPos door=b, upper=b.above(), support=b.east(3), carpet=support.above(), c1=b.south(2),c2=c1.east();
        var ds=Blocks.SPRUCE_DOOR.defaultBlockState().setValue(DoorBlock.FACING,Direction.NORTH).setValue(DoorBlock.OPEN,true);
        put(l,door,ds.setValue(DoorBlock.HALF,DoubleBlockHalf.LOWER));
        put(l,upper,ds.setValue(DoorBlock.HALF,DoubleBlockHalf.UPPER));
        put(l,support,OAK);put(l,carpet,net.minecraft.core.registries.BuiltInRegistries.BLOCK.getValue(net.minecraft.resources.Identifier.fromNamespaceAndPath("minecraft","red_carpet")).defaultBlockState());
        var chest=Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING,Direction.SOUTH).setValue(ChestBlock.TYPE,ChestType.RIGHT);
        // Use the vanilla connected direction rather than assuming handedness.
        c2=ChestBlock.getConnectedBlockPos(c1,chest);
        put(l,c1,chest);put(l,c2,chest.setValue(ChestBlock.TYPE,ChestType.LEFT));
        ((ChestBlockEntity)l.getBlockEntity(c1)).setItem(0,new ItemStack(Items.DIAMOND,3));
        ((ChestBlockEntity)l.getBlockEntity(c2)).setItem(0,new ItemStack(Items.IRON_INGOT,7));
        Map<BlockPos,BlockState> expected=new LinkedHashMap<>();
        for(var p:List.of(door,upper,support,carpet,c1,c2))expected.put(p,l.getBlockState(p));
        String n1=l.getBlockEntity(c1).saveWithoutMetadata(l.registryAccess()).toString();
        String n2=l.getBlockEntity(c2).saveWithoutMetadata(l.registryAccess()).toString();
        long target=System.currentTimeMillis()-1000;
        var blast=new ServerExplosion(l,null,null,null,Vec3.atCenterOf(b),1f,false,Explosion.BlockInteraction.DESTROY);
        var hit=ServerExplosion.class.getDeclaredMethod("interactWithBlocks",List.class);hit.setAccessible(true);
        // The native explosion routine receives only the lower door half, floor, and one chest.
        // Upper door and carpet vanish because vanilla neighbor updates run, not direct hit.
        hit.invoke(blast,new ArrayList<>(List.of(door,support,c1)));
        req(l.getBlockState(upper).isAir()&&l.getBlockState(carpet).isAir(),"fixture must really cascade");
        req(l.getBlockState(c2).getValue(ChestBlock.TYPE)==ChestType.SINGLE,"fixture double-chest must split");
        var analysis=inspect(l,b,target);
        System.out.println("NATIVE_CASCADE_PLAN "+analysis.steps().stream().map(st->st.source().pos()+":"+st.targetState()).toList());
        var rb=rollback(s,l,b,target);
        req(rb.ok(),"rollback refused "+rb.summary());
        List<BlockPos> mismatch=new ArrayList<>();
        for(var en:expected.entrySet())if(!l.getBlockState(en.getKey()).equals(en.getValue()))mismatch.add(en.getKey());
        req(mismatch.isEmpty(),"unrestored structural/fragile cells="+mismatch);
        req(n1.equals(l.getBlockEntity(c1).saveWithoutMetadata(l.registryAccess()).toString())
            &&n2.equals(l.getBlockEntity(c2).saveWithoutMetadata(l.registryAccess()).toString()),"double chest NBT mismatch");
        req(inspect(l,b,target).steps().isEmpty(),"rollback repeated should have zero real changes");
    }
    void autoSplit(MinecraftServer s,ServerLevel l){
        BlockPos b=new BlockPos(30,82,12);clear(l,b);
        BlockPos intact=b,broken=b.east(),tnt=b.east(2);
        long now=System.currentTimeMillis(), build=now-80_000, hazard=now-8000;
        put(l,intact,OAK);
        event(l,intact,build,"PLACE",AIR,OAK,"oak_planks","");
        event(l,broken,build+1000,"PLACE",AIR,OAK,"oak_planks","");
        // Isolated ordinary construction adjustment cannot merge with the later TNT event.
        event(l,b.south(),build+2000,"BREAK",OAK,AIR,"axe","");
        event(l,tnt,hazard,"PLACE",AIR,Blocks.TNT.defaultBlockState(),"tnt","");
        event(l,tnt,hazard+100,"FIRE_IGNITE",Blocks.TNT.defaultBlockState(),AIR,"flint_and_steel","");
        event(l,broken,hazard+500,"EXPLOSION",OAK,AIR,"tnt","");
        var a=inspect(l,b,-1);
        req(a.autoSpikeTimeMs()==hazard,"wrong auto target expected="+hazard+" actual="+a.autoSpikeTimeMs());
        var rb=rollback(s,l,b,-1);
        req(rb.ok()&&l.getBlockState(intact).equals(OAK)&&l.getBlockState(broken).equals(OAK)&&l.getBlockState(tnt).isAir(),"legitimate build removed or damage not restored");
        var post=inspect(l,b,-1);req(post.steps().isEmpty(),"automatic repeat must not propose older construction: "+post);
    }
    void maintenance(MinecraftServer s,ServerLevel l){
        BlockPos b=new BlockPos(12,82,32);clear(l,b);
        long now=System.currentTimeMillis(), cut=now-2000;
        event(l,b,now-3000,"EXPLOSION",OAK,AIR,"tnt","");
        event(l,b,cut+500,"RESTORE",AIR,OAK,"zone_rollback","");
        put(l,b,OAK);
        var a=inspect(l,b,cut);
        req(a.steps().size()==1&&a.steps().getFirst().targetState().equals("minecraft:air"),"maintenance event missing from chronological snapshot");
        var rb=rollback(s,l,b,cut);req(rb.ok()&&l.getBlockState(b).isAir(),"manual snapshot restoration failed");
    }
    void nativePlayer(MinecraftServer s,ServerLevel l)throws Exception{
        BlockPos b=new BlockPos(46,82,12);clear(l,b);
        var profile=new com.mojang.authlib.GameProfile(UUID.nameUUIDFromBytes("fixture-grief-native".getBytes()),"FixtureGrief");
        var cookie=net.minecraft.server.network.CommonListenerCookie.createInitial(profile,false);
        var p=new net.minecraft.server.level.ServerPlayer(s,l,profile,cookie.clientInformation());
        var conn=new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
        var ch=new io.netty.channel.embedded.EmbeddedChannel(conn);
        var address=net.minecraft.network.Connection.class.getDeclaredField("address");address.setAccessible(true);
        address.set(conn,new java.net.InetSocketAddress("127.0.0.1",45011));
        s.getPlayerList().placeNewPlayer(conn,p,cookie);
        p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        me.copimine.fabric.anticheat.FixturePeer.join(p,ch);
        p.connection.teleport(b.getX()+1.5,b.getY(),b.getZ()+2.5,0,0);
        var door=new ItemStack(Items.SPRUCE_DOOR,1);
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,door);
        long beforePlacement=System.currentTimeMillis()-1;
        var base=b.below();
        var hit=new net.minecraft.world.phys.BlockHitResult(Vec3.atCenterOf(base).add(0,0.5,0),Direction.UP,base,false);
        p.gameMode.useItemOn(p,l,door,net.minecraft.world.InteractionHand.MAIN_HAND,hit);
        req(l.getBlockState(b).is(Blocks.SPRUCE_DOOR)&&l.getBlockState(b.above()).is(Blocks.SPRUCE_DOOR),"fixture player placement failed");
        var lower=l.getBlockState(b);var upper=l.getBlockState(b.above());
        var placed=inspect(l,b,beforePlacement);
        req(placed.steps().stream().map(st->st.source().pos()).collect(java.util.stream.Collectors.toSet()).containsAll(List.of(b,b.above())),"native place missing one half");
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,new ItemStack(Items.IRON_AXE));
        long beforeBreak=System.currentTimeMillis();
        req(p.gameMode.destroyBlock(b),"fixture player break failed");
        req(l.getBlockState(b).isAir()&&l.getBlockState(b.above()).isAir(),"fixture break did not remove both halves");
        var broken=GriefRollbackEngine.analyzeZone(l,b.offset(-1,-1,-1),b.offset(1,2,1),p.getGameProfile().name(),GriefRollbackEngine.Mode.DAMAGE,beforeBreak,b);
        req(broken.steps().stream().map(st->st.source().pos()).collect(java.util.stream.Collectors.toSet()).containsAll(List.of(b,b.above())),"native break missing companion half");
        var rb=GriefRollbackEngine.rollbackZoneToTime(s,null,"FixtureAdmin",l,b.offset(-1,-1,-1),b.offset(1,2,1),p.getGameProfile().name(),GriefRollbackEngine.Mode.DAMAGE,beforeBreak);
        req(rb.ok()&&l.getBlockState(b).equals(lower)&&l.getBlockState(b.above()).equals(upper),"player rollback did not restore both halves");
    }
    void noDrops(MinecraftServer s,ServerLevel l){
        BlockPos b=new BlockPos(30,82,32);clear(l,b);
        var c=Blocks.CHEST.defaultBlockState();put(l,b,c);
        ((ChestBlockEntity)l.getBlockEntity(b)).setItem(0,new ItemStack(Items.DIAMOND,4));
        long t=System.currentTimeMillis()-1000;
        event(l,b,t,"PLACE",AIR,c,"chest","");
        var box=new AABB(b).inflate(4);
        int before=l.getEntitiesOfClass(ItemEntity.class,box).size();
        var rb=rollback(s,l,b,t);
        req(rb.ok()&&l.getBlockState(b).isAir(),"rollback did not clear chest");
        int after=l.getEntitiesOfClass(ItemEntity.class,box).size();
        req(after==before,"rollback spawned unwanted inventory entities before="+before+" after="+after);
    }
}

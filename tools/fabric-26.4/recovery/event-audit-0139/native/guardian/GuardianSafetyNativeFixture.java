package me.copimine.fabric.test;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.ReferenceCountUtil;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import me.copimine.fabric.RiftMobs;
import me.copimine.fabric.event.GuardianDirector;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import java.util.BitSet;
import me.copimine.fabric.event.RiftService;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

public final class GuardianSafetyNativeFixture implements DedicatedServerModInitializer {
    final RiftService r=RiftService.get();
    final List<EmbeddedChannel> pipes=new ArrayList<>();
    ServerLevel level;
    ServerPlayer a,b;
    double x,y,z;
    int stage,start;
    float startHp,nearHp;
    long motionAt,missAt;
    Vec3 motionStart,prior,missDirection,missAway;
    boolean moved,ordinaryHit,nearCommitted,nearFinished,walkedAfterMiss,punished;

    @Override public void onInitializeServer(){
        if(!Boolean.getBoolean("copimine.test.guardianSafety"))throw new IllegalStateException("fixture opt-in required");
        ServerTickEvents.END_SERVER_TICK.register(this::tick);
    }
    static void must(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    static Field field(Object obj,String name)throws ReflectiveOperationException{
        var f=obj.getClass().getDeclaredField(name);f.setAccessible(true);return f;
    }
    ServerPlayer join(MinecraftServer server,String name,double dx){
        var profile=new GameProfile(UUID.randomUUID(),name);
        var cookie=CommonListenerCookie.createInitial(profile,false);
        var p=new ServerPlayer(server,level,profile,cookie.clientInformation());
        var connection=new Connection(PacketFlow.SERVERBOUND);
        var pipe=new EmbeddedChannel(connection);
        pipes.add(pipe);server.getPlayerList().placeNewPlayer(connection,p,cookie);
        p.setGameMode(GameType.SURVIVAL);
        p.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);p.setHealth(100);
        Object packet;ClientboundPlayerPositionPacket position=null;
        while((packet=pipe.readOutbound())!=null){
            if(packet instanceof ClientboundPlayerPositionPacket v)position=v;
            ReferenceCountUtil.release(packet);
        }
        if(position!=null){
            var v=position.change().position();
            p.connection.handleAcceptTeleportPacket(new ServerboundAcceptTeleportationPacket(position.id(),v.x,v.y,v.z,p.getYRot(),p.getXRot()));
        }
        p.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
        place(p,new Vec3(x+dx,y,z));
        return p;
    }
    static void place(ServerPlayer p,Vec3 at){
        p.snapTo(at.x,at.y,at.z,0,0);
        p.setDeltaMovement(Vec3.ZERO);p.resetFallDistance();
    }
    Vec3 farSide(RiftMobs.Guardian boss,double distance){
        double dir=boss.getX()>=x?-1:1;
        return new Vec3(boss.getX()+dir*distance,boss.getY(),boss.getZ());
    }
    boolean beamSafe, warningWholeAgain, removedBeamWall;
    boolean changedDuringLive, awaitingNewWarning;
    long phaseIICast, phaseIIIHit, mutationAt, oldWarnId, startPhaseIII, retryWarningAt;
    float beyondBefore, insideBefore, oldHotHp;
    long newWarnId;
    int warningWindows;
    Object inferno, plan, grid;
    BlockPos materialCell, removedSupport;
    net.minecraft.world.level.block.state.BlockState originalMaterial, originalSupport;

    Vec3 inside,beyond,heatFeet;
    final java.util.List<BlockPos> wall=new java.util.ArrayList<>();

    static Object access(Object target,String name,Class<?>[] sig,Object... args) throws Exception {
        var m=target.getClass().getDeclaredMethod(name,sig);m.setAccessible(true);return m.invoke(target,args);
    }
    static int gridAt(Object g,int x,int z) throws Exception {
        return (int)access(g,"at",new Class<?>[]{int.class,int.class},x,z);
    }
    static int coordinate(Object g,String method,int i) throws Exception {
        return (int)access(g,method,new Class<?>[]{int.class},i);
    }
    static final Class<?>[] EMPTY={};
    static void health(ServerPlayer p){p.setHealth(p.getMaxHealth());}
    void placeWall(BlockPos face,int width,int height) {
        for(int dz=-width;dz<=width;dz++)for(int dy=0;dy<height;dy++){
            var cell=face.offset(0,dy,dz);
            must(level.getBlockState(cell).isAir(),"test wall would change an existing block");
            must(level.setBlockAndUpdate(cell,Blocks.POLISHED_DEEPSLATE.defaultBlockState()),"test wall was not placed");
            wall.add(cell);
        }
    }
    void removeWall() {
        for(var cell:wall)must(level.setBlockAndUpdate(cell,Blocks.AIR.defaultBlockState()),"test wall was not removed");
        wall.clear();
    }
    private void configure(MinecraftServer server, int phase) {
        must(r.setArenaAt(server,x,y,z,34)==1,"arena setup");
        must(r.boss(a,phase)==1,"enter Guardian practice form "+phase);
    }
    private Vec3 floorCell(int i) throws Exception {
        var floor=(int[])access(grid,"floor",EMPTY);
        return new Vec3(coordinate(grid,"x",i)+.5,floor[i]/16d,coordinate(grid,"z",i)+.5);
    }
    private int nextSafe(BitSet safe,int after){
        int next=safe.nextSetBit(after);
        return next>=0?next:safe.nextSetBit(0);
    }
    private Vec3 pickExitAfterWatch(RiftMobs.Guardian boss) throws Exception {
        var safe=(BitSet)access(plan,"safe",EMPTY);
        var hot=(BitSet)access(plan,"hot",EMPTY);
        must(safe.cardinality()>60,"fixture needs a wider map than rolling watch");
        int scan=field(inferno,"watchIndex").getInt(inferno);
        BitSet scheduled=new BitSet();
        for(int i=0;i<46;i++){
            int at=nextSafe(safe,scan);scan=at+1;
            var cell=floorCell(at);
            for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++){
                int edge=gridAt(grid,(int)Math.floor(cell.x)+dx,(int)Math.floor(cell.z)+dz);
                if(edge>=0)scheduled.set(edge);
            }
        }
        int[] dx={1,-1,0,0},dz={0,0,1,-1};
        for(int exit=safe.nextSetBit(0);exit>=0;exit=safe.nextSetBit(exit+1)){
            if(scheduled.get(exit))continue;
            var escape=floorCell(exit);
            if(escape.subtract(boss.position()).horizontalDistance()<10)continue;
            var face=BlockPos.containing(escape);
            if(!level.getBlockState(face).isAir()||!level.getBlockState(face.above()).isAir())continue;
            for(int dir=0;dir<4;dir++){
                int from=gridAt(grid,face.getX()+dx[dir],face.getZ()+dz[dir]);
                if(from>=0&&hot.get(from)){
                    heatFeet=floorCell(from);
                    return escape;
                }
            }
        }
        throw new AssertionError("no mutable escape branch beyond next 46 watched cells");
    }
    private void tick(MinecraftServer server){
        try{
            for(var pipe:pipes){Object packet;while((packet=pipe.readOutbound())!=null)ReferenceCountUtil.release(packet);}
            if(stage<0)return;
            int now=server.getTickCount();
            if(stage==0 && now>=20){
                level=server.overworld();var spawn=level.getRespawnData().pos();
                x=spawn.getX()+.5;z=spawn.getZ()+.5;level.getChunk(spawn);
                y=level.getHeight(Heightmap.Types.MOTION_BLOCKING,(int)Math.floor(x),(int)Math.floor(z));
                a=join(server,"GuardianSafetyA",10);b=join(server,"GuardianSafetyB",-10);
                configure(server,2);
                server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),"tick rate 78");
                server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),"difficulty normal");
                server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),"gamerule natural_health_regeneration false");
                start=now;stage=1;return;
            }
            if(stage==0)return;
            must(now-start<4500,"fixture timed out stage="+stage+" "+r.statusLine());
            var boss=r.bossMob();if(boss==null || !r.bossVulnerable(boss))return;
            var director=(GuardianDirector)field(r,"director").get(r);
            long tick=r.bossTick();
            if(stage==1){
                must(boss.phase()==1,"phase II practice");
                var base=boss.position();
                beyond=base.add(21,0,0);inside=base.add(6.7,0,0);
                place(a,beyond);place(b,inside);health(a);health(b);
                beyondBefore=a.getHealth();insideBefore=b.getHealth();
                placeWall(BlockPos.containing(base.add(9,0,0)),3,6);
                phaseIICast=tick;
                var kind=GuardianDirector.Skill.BEAM;
                var cast=new GuardianDirector.Cast(kind,a.getUUID(),beyond.x,beyond.y+1,beyond.z,tick);
                field(director,"cast").set(director,cast);
                boss.cast(kind.id,kind.ticks);
                var strikes=field(r,"strikes").get(r);
                access(strikes,"lock",new Class<?>[]{RiftMobs.Guardian.class,GuardianDirector.Cast.class,r.bossArena().getClass()},boss,cast,r.bossArena());
                stage=2;return;
            }
            if(stage==2){
                place(a,beyond);place(b,inside);
                long age=tick-phaseIICast;
                if(!removedBeamWall&&age==GuardianDirector.Skill.BEAM.impact-4){removeWall();removedBeamWall=true;}
                if(age<GuardianDirector.Skill.BEAM.impact+1)return;
                float far=beyondBefore-a.getHealth(),near=insideBefore-b.getHealth();
                must(near>0 && removedBeamWall,"II fixture did not exercise a live stock beam: "+near);
                beamSafe=far==0;
                System.out.println("GUARDIAN_SAFETY_II nearHit="+near+" beyondOriginalWallHit="+far+" covered="+beamSafe);
                must(r.stop(a)==1,"cleanup of phase II practice");
                place(a,new Vec3(x+6,y,z));place(b,new Vec3(x-6,y,z));
                health(a);health(b);configure(server,3);
                inferno=field(r,"inferno").get(r);startPhaseIII=tick;stage=3;return;
            }
            if(stage==3){
                must(boss.phase()==2,"phase III practice");
                field(director,"ready").setLong(director,Long.MAX_VALUE);
                field(director,"magicReady").setLong(director,Long.MAX_VALUE);
                if(!field(inferno,"hot").getBoolean(inferno))return;
                plan=field(inferno,"plan").get(inferno);
                grid=access(plan,"grid",EMPTY);
                var hot=(BitSet)access(plan,"hot",EMPTY);
                for(int i=hot.nextSetBit(0);i>=0;i=hot.nextSetBit(i+1)){
                    var feet=floorCell(i);
                    if(feet.subtract(boss.position()).horizontalDistance()>=10 && feet.subtract(new Vec3(x,feet.y,z)).horizontalDistance()<27){
                        heatFeet=feet;break;
                    }
                }
                must(heatFeet!=null,"real hot tile not found");
                place(a,heatFeet);health(a);oldHotHp=a.getHealth();stage=4;return;
            }
            if(stage==4){
                place(a,heatFeet);
                if(phaseIIIHit==0 && a.getHealth()<oldHotHp){
                    phaseIIIHit=tick;oldHotHp=a.getHealth();
                }
                if(phaseIIIHit==0 || tick-phaseIIIHit<19)return;
                var exit=pickExitAfterWatch(boss);
                place(a,heatFeet);oldHotHp=a.getHealth();
                oldWarnId=field(inferno,"floorId").getLong(inferno);
                placeWall(BlockPos.containing(exit),0,2);
                mutationAt=tick;changedDuringLive=true;stage=5;return;
            }
            if(stage==5){
                place(a,heatFeet);
                boolean hot=field(inferno,"hot").getBoolean(inferno);
                float later=oldHotHp-a.getHealth();
                System.out.println("GUARDIAN_SAFETY_III nextTick="+(tick-mutationAt)+" staleDamage="+later+" stillHot="+hot);
                if(hot || later>0 || !beamSafe){
                    must(r.stop(a)==1,"old fixture cleanup");
                    must(false,"removed-wall beam or stale route damages unannounced area");
                }
                removeWall();stage=6;return;
            }
            if(stage==6){
                long id=field(inferno,"floorId").getLong(inferno);
                boolean hot=field(inferno,"hot").getBoolean(inferno);
                if(id!=0 && id!=oldWarnId && id!=newWarnId){
                    newWarnId=id;retryWarningAt=tick;warningWindows++;
                    must(warningWindows==1,"same-shape terrain restarted the warning");
                    plan=field(inferno,"plan").get(inferno);grid=access(plan,"grid",EMPTY);
                    var same=pickExitAfterWatch(boss);
                    materialCell=BlockPos.containing(same.add(0,-.05,0));
                    originalMaterial=level.getBlockState(materialCell);
                    must(!originalMaterial.isAir() &&
                            level.setBlockAndUpdate(materialCell,Blocks.COBBLED_DEEPSLATE.defaultBlockState()),
                            "test-only equivalent support material was not changed");
                }
                if(!hot)return;
                must(retryWarningAt>mutationAt && tick-retryWarningAt==100,"fresh warning wasn't exactly 100t");
                must(level.setBlockAndUpdate(materialCell,originalMaterial),"restore equivalent material");
                var exit=pickExitAfterWatch(boss);
                place(a,heatFeet);oldHotHp=a.getHealth();
                removedSupport=BlockPos.containing(exit.add(0,-.05,0));
                originalSupport=level.getBlockState(removedSupport);
                must(!originalSupport.isAir() && level.setBlockAndUpdate(removedSupport,Blocks.AIR.defaultBlockState()),"safe support was not removed");
                mutationAt=tick;stage=7;return;
            }
            if(stage==7){
                boolean hot=field(inferno,"hot").getBoolean(inferno);
                float later=oldHotHp-a.getHealth();
                must(!hot && later==0,"destroyed support wasn't protected immediately: "+later);
                must(level.setBlockAndUpdate(removedSupport,originalSupport),"restore support");
                must(r.stop(a)==1,"clean practice stop");
                System.out.println("GUARDIAN_SAFETY_NATIVE_PASS both=true newWarningTicks=100 sameShapeStable=true supportRemovalNextTick="+(tick-mutationAt));
                stage=-1;server.halt(false);
            }
        }catch(Throwable failure){
            System.err.println("GUARDIAN_SAFETY_NATIVE_FAIL stage="+stage);
            failure.printStackTrace();stage=-1;server.halt(false);
        }
    }
}

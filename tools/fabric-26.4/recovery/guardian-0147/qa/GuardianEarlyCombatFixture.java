package me.copimine.fabric.event;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.ReferenceCountUtil;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import me.copimine.fabric.RiftMobs.Guardian;
import me.copimine.fabric.InfernoFrame;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.impl.networking.RegistrationPayload;
import net.minecraft.core.BlockPos;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ServerboundKeepAlivePacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

public final class GuardianEarlyCombatFixture implements DedicatedServerModInitializer {
    final RiftService service = RiftService.get();
    final List<Client> clients = new ArrayList<>();
    ServerLevel level;
    Vec3 center;
    GuardianDirector director;
    GuardianStrikes strikes;
    int started = -1;
    int caseIndex, lastAt;
    boolean done;
    ServerPlayer target, other, legacy;
    private record Client(ServerPlayer p, EmbeddedChannel c) {}

    @Override public void onInitializeServer() {
        check(Boolean.getBoolean("copimine.test.guardianEarly"), "isolated fixture only");
        ServerTickEvents.END_SERVER_TICK.register(this::testTick);
    }

    private void testTick(MinecraftServer server) {
        if (done) return;
        try {
            for (Client c : clients) {
                Object packet;
                while ((packet = c.c.readOutbound()) != null) {
                    if (packet instanceof ClientboundKeepAlivePacket k)
                        c.p.connection.handleKeepAlive(new ServerboundKeepAlivePacket(k.getId()));
                    ReferenceCountUtil.release(packet);
                }
            }
            int now = server.getTickCount();
            if (started < 0) {
                if (now < 25) return;
                GuardianRiftWhiffRed.main(new String[0]); // Exact historical RED executed in transformed runtime.
                checkCounterWindow();
                level = server.overworld();
                BlockPos spawn = level.getRespawnData().pos();
                level.getChunk(spawn.getX() >> 4, spawn.getZ() >> 4);
                center = new Vec3(spawn.getX()+.5, level.getHeight(Heightmap.Types.MOTION_BLOCKING,
                        spawn.getX(),spawn.getZ()),spawn.getZ()+.5);
                check(center.y>level.getMinY() && level.getBlockState(BlockPos.containing(center.subtract(0,1,0)))
                        .is(Blocks.DEEPSLATE),"fixture needs explicitly configured real flat floor "+center);
                target = connect(server,"GuardianEarlyTarget",true);
                other = connect(server,"GuardianEarlyOther",true);
                legacy = connect(server,"GuardianEarlyLegacy",false);
                director = (GuardianDirector) field(service,"director");
                strikes = (GuardianStrikes) field(service,"strikes");
                check(service.setArenaAt(server, center.x,center.y,center.z,36) == 1, "flat arena setup");
                check(service.boss(target,2) == 1, "real phase II preview");
                server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "tick rate 55");
                started = now;
                return;
            }
            check(now-started<1600,"preview watchdog for case "+caseIndex+" "+service.statusLine());
            Guardian boss=service.bossMob();
            if (boss==null || !service.bossVulnerable(boss)) return;
            if (caseIndex < 6) {
                check(boss.phase()==1,"phase II actor");
                if(now-lastAt<27)return;
                check(service.bossPlayers().containsAll(List.of(target,other,legacy)), "real roster includes three clients");
                verifyRealShove(boss,caseIndex++);
                lastAt=now;
                return;
            }
            if (caseIndex == 6) {
                if(now-lastAt<35)return;
                check(service.stop(target)==1,"close phase-II practice");
                floorReset();
                check(service.boss(target,3)==1,"real phase III preview");
                caseIndex++;
                return;
            }
            if(boss.phase()!=2)return;
            var inferno = (InfernoController)field(service,"inferno");
            if(inferno.scenePlan()==null)return;
            check(service.bossPlayers().containsAll(List.of(target,other,legacy)), "phase III real roster");
            verifyRare(inferno,boss);
            System.out.println("GUARDIAN_EARLY_NATIVE_PASS");
            done=true;
            server.halt(false);
        } catch(Throwable failure) {
            System.err.println("GUARDIAN_EARLY_NATIVE_FAILED case="+caseIndex);
            failure.printStackTrace();
            done=true;
            server.halt(false);
        }
    }

    private ServerPlayer connect(MinecraftServer server,String name,boolean negotiated) {
        var profile=new GameProfile(UUID.randomUUID(),name);
        var cookie=CommonListenerCookie.createInitial(profile,false);
        var p=new ServerPlayer(server,level,profile,cookie.clientInformation());
        var connection=new Connection(PacketFlow.SERVERBOUND);
        var ch=new EmbeddedChannel(connection);
        clients.add(new Client(p,ch));
        server.getPlayerList().placeNewPlayer(connection,p,cookie);
        p.setGameMode(GameType.SURVIVAL);
        place(p,center.add(6,0,0));
        if(negotiated)p.connection.handleCustomPayload(new ServerboundCustomPayloadPacket(
                new RegistrationPayload(RegistrationPayload.REGISTER,List.of(InfernoFrame.ID.id()))));
        check(ServerPlayNetworking.canSend(p,InfernoFrame.ID)==negotiated,"actual protocol capability "+name);
        return p;
    }

    private static void place(ServerPlayer p,Vec3 at) {
        p.snapTo(at.x,at.y,at.z,0,0);p.setDeltaMovement(Vec3.ZERO);p.fallDistance=0;
    }

    private void verifyRealShove(Guardian boss,int mode) {
        // Use the real director and an impact selected by its normal sequence;
        // elapsed time is compressed here, never a fake hurt result or a forged contact receipt.
        final long base=level.getGameTime()+5;
        director.enter(1,base,0);
        Vec3 origin=center;
        boss.snapTo(origin.x,origin.y,origin.z,0,0);
        Vec3 forward=origin.add(3.2,0,0);
        place(target,forward);
        place(other,origin.add(-5,0,0));
        place(legacy,origin.add(-8,0,0));
        target.setGameMode(GameType.SURVIVAL);
        target.setHealth(target.getMaxHealth());
        other.setHealth(other.getMaxHealth());
        var id=target.getUUID();
        for(long offset: new long[]{40,140}) {
            var pre=director.begin(base+offset,id,forward.x,forward.y,forward.z,3.2,1);
            check(pre!=null,"preceding real cast");
            director.recover(pre.start()+pre.skill().ticks);
        }
        var shove=director.begin(base+240,id,forward.x,forward.y,forward.z,3.2,1);
        check(shove!=null&&shove.skill()==GuardianDirector.Skill.SHOVE,"real phase-II SHOVE selection");
        strikes.lock(boss,shove,service.bossArena());
        List<BlockPos> fixtureBlocks=new ArrayList<>();
        if(mode==1 || mode==2)place(target,origin.add(0,0,4)); // sidestep; aim was already locked
        if(mode==2)place(other,forward);                      // an actual bystander receives native damage
        if(mode==3) {
            for (int dy=0;dy<2;dy++) fixtureStone(BlockPos.containing(forward.add(0,dy,0)),fixtureBlocks);
            place(target,forward.add(0,2,0));                 // inside native +2.6 height, different deck
        }
        if(mode==5) {
            for (int dy=0;dy<3;dy++)
                fixtureStone(BlockPos.containing(origin.add(1.7,dy,0)),fixtureBlocks);
        }
        if(mode==4)target.setGameMode(GameType.CREATIVE);     // game rejects an otherwise valid target
        float before=target.getHealth(), secondary=other.getHealth();
        if(mode==0)check(EarlyGuardianTerrain.physicalDeck(boss,origin,target,shove.skill()), "same deck must be real");
        strikes.resolve(boss,shove,shove.start()+shove.skill().impact);
        check((target.getHealth()<before)==(mode==0),"target lost health incorrectly mode "+mode+" hp "+before+" -> "+target.getHealth());
        check((other.getHealth()<secondary)==(mode==2),"bystander actual hit mismatch mode "+mode);
        long end=shove.start()+shove.skill().ticks;
        director.recover(end);
        var next=director.begin(end+20,id,forward.x+5,forward.y,forward.z,8.2,1);
        check((next!=null&&next.skill()==GuardianDirector.Skill.FAN)==(mode==0),
                "real follow-up mismatch mode "+mode+" next "+next);
        target.setGameMode(GameType.SURVIVAL);
        for(BlockPos b:fixtureBlocks)level.removeBlock(b,false);
        floorReset();
        // Clear the fixture-only future timestamps before returning to server ticks.
        director.enter(1,level.getGameTime(),0);
        System.out.printf("GUARDIAN_EARLY_SHOVE mode=%d target=%.1f->%.1f bystander=%.1f->%.1f followUp=%s%n",
                mode,before,target.getHealth(),secondary,other.getHealth(),next!=null);
    }

    private void verifyRare(InfernoController inferno, Guardian boss) throws Exception {
        // As with the physical cast, synthesize only scheduling. Mask and collisions are built by
        // live native terrain/geometry; the wrapping branch and hurt result are not modeled.
        var start=InfernoController.class.getDeclaredMethod("startRare",ServerLevel.class, Guardian.class,
                ArenaConfig.class,InfernoClock.Kind.class,long.class,int.class);
        start.setAccessible(true);
        var viewType=Class.forName("me.copimine.fabric.event.InfernoController$View");
        var ctor=viewType.getDeclaredConstructor(ServerPlayer.class,long.class,boolean.class);
        ctor.setAccessible(true);
        var contact=InfernoController.class.getDeclaredMethod("rareContact",ServerLevel.class,Guardian.class,
                viewType,InfernoClock.Kind.class,long.class);
        contact.setAccessible(true);
        long n=level.getGameTime();
        start.invoke(inferno,level,boss,service.bossArena(),InfernoClock.Kind.FORGE,n,3);
        var plan=inferno.scenePlan();
        var mask=(InfernoGeometry.Mask)field(inferno,"rareMask");
        check(mask!=null && mask.cells().cardinality()>0,"real forge picked populated native terrain mask");
        int cell=mask.cells().nextSetBit(0);
        var grid=plan.grid();
        Vec3 p=new Vec3(grid.cx(cell),mask.height(cell)/16.0,grid.cz(cell));
        place(target,p);
        place(legacy,p);
        target.setHealth(target.getMaxHealth());
        legacy.setHealth(legacy.getMaxHealth());
        contact.invoke(inferno,level,boss,ctor.newInstance(legacy,n-200,false),InfernoClock.Kind.FORGE,n+100);
            check(legacy.getHealth()==legacy.getMaxHealth(),"unnegotiated client took invisible rare damage");
        var view = ctor.newInstance(target,n-200,true);
        contact.invoke(inferno,level,boss,view,InfernoClock.Kind.FORGE,n+100);
        float first=target.getHealth();
        check(first < target.getMaxHealth(),"negotiated same-ground client missed native rare hit");
        check(field(inferno,"rareHit") instanceof java.util.Set<?> receipts && receipts.equals(java.util.Set.of(target.getUUID())),
                "only actual accepted UUID is stamped for rare cast");
        target.setHealth(target.getMaxHealth());
        contact.invoke(inferno,level,boss,view,InfernoClock.Kind.FORGE,n+125);
        check(target.getHealth()==target.getMaxHealth(),"one rare cast accepted target more than once");
        System.out.println("GUARDIAN_EARLY_FORGE realNativeMask="+mask.cells().cardinality()
                +" typed="+first+" legacy="+legacy.getHealth()+" oncePerLease=true");
    }

    private void fixtureStone(BlockPos p,List<BlockPos> result) {
        check(level.getBlockState(p).isAir(),"fixture ledge unexpectedly occupied "+p);
        check(level.setBlockAndUpdate(p,Blocks.STONE.defaultBlockState()),"fixture ledge not set");
        result.add(p);
    }

    private void floorReset() {
        place(target,center.add(9,0,0));
        place(other,center.add(-9,0,0));
        place(legacy,center.add(0,0,-9));
    }

    private static Object field(Object o,String name) throws Exception {
        Field f=o.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(o);
    }

    private static void checkCounterWindow() throws Exception {
        int[] expected={16,12,10};
        for(int form=0;form<3;form++) {
            var d=new GuardianDirector();d.enter(form,0,0);
            var first=d.begin(40,UUID.randomUUID(),3,72,0,3,1);
            check(first!=null&&first.skill()==GuardianDirector.Skill.SWIPE,"expected opening swipe "+form);
            long end=first.start()+first.skill().ticks;
            d.recover(end);
            check((long)field(d,"ready")==end+expected[form],"wrong whiff cooldown phase="+form);
        }
        var d=new GuardianDirector();d.enter(3,0,0);
        var first=d.begin(40,UUID.randomUUID(),3,72,0,3,1);
        check(first!=null,"real form-IV melee");
        long end=first.start()+first.skill().ticks;
        d.recover(end);
        int stock=switch(first.skill()) {
            case SWIPE -> 7;
            case CLEAVE -> 10;
            default -> 9;
        };
        check((long)field(d,"ready")==end+stock,"existing phase IV recovery was changed");
        System.out.println("GUARDIAN_EARLY_WHIFF windows=16/12/10 ivUnchanged="+stock);
    }

    private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
}

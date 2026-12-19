package me.copimine.fabric.event;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.ReferenceCountUtil;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import me.copimine.fabric.Protocol;
import me.copimine.fabric.RiftMobs;
import me.copimine.fabric.SealTentacleStrikeFrame;
import me.copimine.fabric.SealTentacleStrikePose;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.impl.networking.RegistrationPayload;
import net.minecraft.core.BlockPos;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.level.block.Blocks;

public final class StrikeNativeFixture implements DedicatedServerModInitializer {
    final RiftService svc=RiftService.get();
    ServerLevel world;
    Fighter a,b,c,d;
    double x,y,z;
    SealTentacleStrikeFrame frame;
    BlockPos wall;
    int start=-1,phaseAt=-1, warm=-1, finishA, finishB, finishC, finishD, reads, clean, legacyFrames, dLate;
    float previousA,previousB,previousC,previousD;
    long tickNano; double acquisitionMs;
    boolean done,lateCap,observing,scenicWall,stable=true;
    final String mode=System.getProperty("copimine.test.strikeMode","combat");
    record Fighter(ServerPlayer player,EmbeddedChannel channel) {}
    @Override public void onInitializeServer() {
        check(Boolean.getBoolean("copimine.test.tentacleStrike"),"must opt in");
        ServerTickEvents.START_SERVER_TICK.register(this::before);
        ServerTickEvents.END_SERVER_TICK.register(this::after);
    }

    private Fighter player(MinecraftServer s,String name,double ox,double oz,boolean typed) {
        var profile=new GameProfile(UUID.randomUUID(),name);
        var cookie=CommonListenerCookie.createInitial(profile,false);
        var p=new ServerPlayer(s,world,profile,cookie.clientInformation());
        var connection=new Connection(PacketFlow.SERVERBOUND);
        var channel=new EmbeddedChannel(connection);
        s.getPlayerList().placeNewPlayer(connection,p,cookie);
        p.snapTo(x+ox,y,z+oz,0,0);
        enable(p,typed);
        return new Fighter(p,channel);
    }
    private static void enable(ServerPlayer p, boolean typed) {
        var types=new ArrayList<>(List.of(Protocol.State.ID.id()));
        if(typed) types.add(SealTentacleStrikeFrame.TYPE.id());
        p.connection.handleCustomPayload(new ServerboundCustomPayloadPacket(new RegistrationPayload(RegistrationPayload.REGISTER,types)));
    }

    private void before(MinecraftServer s) {
        tickNano=System.nanoTime();
        if(done || start<0)return;
        try {
            var boss=svc.bossMob();
            if(boss==null || boss.phase()!=3 || !svc.phase().name().equals("BOSS_ACTIVE"))return;
            if(phaseAt<0)phaseAt=s.getTickCount();
            int elapsed=s.getTickCount()-phaseAt;
            if(frame==null) {
                // Stabilize a level lane in this disposable world, not the scheduler or damage paths.
                boss.snapTo(x,y,z,-90,0);
                for(var f:List.of(a,b,c,d)) f.player.setHealth(f.player.getMaxHealth());
                a.player.snapTo(x+10.5,y,z,0,0);
                b.player.snapTo(x+10.5,y,z+2.7,0,0);
                c.player.snapTo(x+10.5,y,z-3.0,0,0);
                d.player.snapTo(x+11.5,y,z+4,0,0);
                if(!lateCap&&elapsed==250) {
                    check(reads==0&&legacyFrames>0,"legacy negotiation must prevent invisible attack, not freeze old protocol");
                    enable(c.player,true);lateCap=true;
                }
            } else {
                long age=world.getGameTime()-frame.startTick();
                var anchor=SealTentacleStrikePose.grounded(frame).get(6);
                double ux=-Math.sin(frame.yaw()),uz=Math.cos(frame.yaw());
                if(age<12) {
                    for(var q:List.of(a,b,c,d)) q.player.setHealth(q.player.getMaxHealth());
                }
                if(age>=8&&age<25) {
                    a.player.snapTo(anchor.x(),frame.y(),anchor.z(),0,0);
                    b.player.snapTo(anchor.x()+ux*2.7,frame.y(),anchor.z()+uz*2.7,0,0);
                    c.player.snapTo(anchor.x()-ux*2.8,frame.y(),anchor.z()-uz*2.8,0,0);
                }
                if(mode.equals("combat")) {
                    if(age>=17 && age<=26)d.player.snapTo(x+45,y,z,0,0);
                    if(age==31)d.player.snapTo(anchor.x(),frame.y(),anchor.z(),0,0);
                    if(age>=27&&age<=37) {
                        c.player.setNoGravity(true);
                        c.player.snapTo(anchor.x(),frame.y()+4.4,anchor.z(),0,0);
                    }
                }
                if(age==20&&mode.equals("wall")) {
                    wall=BlockPos.containing(anchor.x(),frame.y(),anchor.z());
                    check(world.setBlock(wall,Blocks.BEDROCK.defaultBlockState(),18),"wall fixture");
                    check(world.setBlock(wall.above(),Blocks.BEDROCK.defaultBlockState(),18),"wall fixture high");
                    scenicWall=true;
                }
                if(age==18&&mode.equals("phase")) boss.phase(2);
            }
        } catch(Throwable t){fail(s,t);}
    }

    private void after(MinecraftServer s) {
        if(done)return;
        try {
            if(start<0) {
                if(s.getTickCount()<25)return;
                check(Files.readString(Path.of("loopback-fixture.marker")).equals("isolated-seal-test\n"),"loopback marker");
                world=s.overworld();var p=world.getRespawnData().pos(); x=p.getX()+.5;z=p.getZ()+.5;
                y=72;
                for(int i=-3;i<=3;i++)for(int j=-3;j<=3;j++)world.getChunk(Math.floorDiv(p.getX(),16)+i,Math.floorDiv(p.getZ(),16)+j);
                for(int fx=-36;fx<=36;fx++)for(int fz=-36;fz<=36;fz++)
                    world.setBlock(new BlockPos(p.getX()+fx,71,p.getZ()+fz),Blocks.DEEPSLATE_TILES.defaultBlockState(),18);
                a=player(s,"StrikeVictim",10,0,true); b=player(s,"StrikeDodge",10,3,true); c=player(s,"StrikeLegacy",10,-3,false); d=player(s,"StrikeRejoin",10,4,true);
                check(svc.setArenaAt(s,x,y,z,34)==1,"arena setup");
                check(svc.boss(a.player,4)==1,"training IV entry");
                start=s.getTickCount();
                s.getCommands().performPrefixedCommand(s.createCommandSourceStack(),"tick rate 65");
                return;
            }
            check(s.getTickCount()-start<1800,"actual heavy slot did not finish in time (phase="+phaseAt+" cap="+lateCap+" frame="+frame+")");
            drain(a,0);drain(b,1);drain(c,2);drain(d,3);
            if(frame==null) {
                if(phaseAt>0&&(s.getTickCount()-phaseAt)%200==110) diagnostic();
                return;
            }
            long age=world.getGameTime()-frame.startTick();
            if(age<13) { previousA=a.player.getHealth();previousB=b.player.getHealth();previousC=c.player.getHealth();previousD=d.player.getHealth(); }
            else {
                if(a.player.getHealth()<previousA-.01f)finishA++;
                if(b.player.getHealth()<previousB-.01f)finishB++;
                if(c.player.getHealth()<previousC-.01f)finishC++;
                if(d.player.getHealth()<previousD-.01f)finishD++;
                previousA=a.player.getHealth();previousB=b.player.getHealth();
                previousC=c.player.getHealth();previousD=d.player.getHealth();
            }
            if(clean==0 || age<27)return;
            check(stable&&reads>=2,"immutable LOCK after several heartbeat packets");
            check(lateCap&&legacyFrames>0,"legacy listener safe");
            if(mode.equals("wall")) {
                check(scenicWall&&world.getBlockState(wall).is(Blocks.BEDROCK)&&finishA==0&&finishB==0,
                    "wall must cancel protected damage without touching bedrock: "+finishA+" / "+finishB);
            } else if(mode.equals("phase")) {
                check(finishA==0&&finishB==0,"phase exit must not deal damage");
            } else {
                check(finishA==1&&finishB==0,"one accepted on-lane hit; sidestep safe: "+finishA+" / "+finishB);
                check(finishC==0,"vertical false hit");
                check(finishD==0&&dLate>0,"rejoined after warning, receives visual but not damage");
                check(age>=SealTentacleStrikePose.LIFE-1,"combat lease expiry");
            }
            done=true;
            System.out.printf("SEAL_TENTACLE_NATIVE_PASS mode=%s warm=%d packets=%d clear=%d legacyProtocol=%d acceptedA=%d acceptedB=%d above=%d rejoin=%d rejoinVisual=%d acquireWholeTickMs=%.3f%n",
                mode,warm,reads,clean,legacyFrames,finishA,finishB,finishC,finishD,dLate,acquisitionMs);
            s.halt(false);
        } catch(Throwable t){fail(s,t);}
    }

    private void drain(Fighter f,int ix) {
        for(Object item;(item=f.channel.readOutbound())!=null;) {
            try {
                if(item instanceof ClientboundCustomPayloadPacket packet) {
                    if(ix==2&&packet.payload() instanceof Protocol.State)legacyFrames++;
                    if(packet.payload() instanceof SealTentacleStrikeFrame rec) {
                        if(ix==2&&!lateCap) throw new AssertionError("unnegotiated S2C");
                        if(ix==0&&rec.mode()==SealTentacleStrikeFrame.START) {
                            if(frame==null) {
                                acquisitionMs=(System.nanoTime()-tickNano)/1e6;
                                frame=rec;warm=world.getServer().getTickCount()-phaseAt;
                                check(warm>=250,"legacy gate opened too soon");
                                check(frame.startTick()==world.getGameTime(),"fresh cast start");
                            }
                            stable&=frame.equals(rec);
                            reads++;
                        }
                        if(ix==3&&rec.mode()==SealTentacleStrikeFrame.START&&world.getGameTime()-rec.startTick()>=31)dLate++;
                        if(ix==0&&rec.mode()==SealTentacleStrikeFrame.CLEAR) {
                            check(rec.equals(frame.clear()),"clear exact lease id");
                            clean++;
                        }
                    }
                }
            } finally {ReferenceCountUtil.release(item);}
        }
    }

    private Object reflected(Object owner,String key) throws Exception {
        var f=owner.getClass().getDeclaredField(key);f.setAccessible(true);return f.get(owner);
    }
    private void diagnostic() throws Exception {
        var boss=svc.bossMob(); if(boss==null)return;
        var slot=(LastSealController)reflected(svc,"lastSeal");
        Object strike=reflected(slot,"copimine$tentacleStrike");
        var target=a.player;
        double dx=target.getX()-boss.getX(),dz=target.getZ()-boss.getZ(),d=Math.hypot(dx,dz);
        double ground=svc.bossHazardFloor(boss.getX(),boss.getZ(),boss.getY());
        double dGround=svc.bossHazardFloor(target.getX(),target.getZ(),target.getY());
        boolean terrain=false,clear=false,lift=false;
        if(Double.isFinite(ground)&&d>1) {
            var f=new SealTentacleStrikeFrame(svc.bossGeneration(),world.getGameTime()+1,world.getGameTime(),boss.getId(),
                SealTentacleStrikeFrame.START,world.dimension().identifier().toString(),boss.getX()+dx/d*1.75,ground,boss.getZ()+dz/d*1.75,
                Math.atan2(dz,dx),Math.clamp(d+1.25,11,17));
            terrain=SealTentacleStrikeTerrain.validFootprint(svc,world,f);
            clear=SealTentacleStrikeTerrain.clear(world,boss,SealTentacleStrikePose.sweeps(f,28,36));
            lift=SealTentacleStrikeTerrain.clear(world,boss,SealTentacleStrikePose.sweeps(f,0,28));
        }
        var caps=svc.bossPlayers().stream().map(p->p.getName().getString()+":"+
            net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.canSend(p,SealTentacleStrikeFrame.TYPE)).toList();
        System.out.printf("STRIKE_DEBUG now=%s ready=%s retry=%s slotBusy=%s globalReady=%s actual=%s range=%.2f ground=%s targetFloor=%s bossY=%s yaw=%s los=%s footprint=%s descent=%s lift=%s caps=%s%n",
            svc.bossTick(),strike==null?"null":reflected(strike,"readyAt"),strike==null?"null":reflected(strike,"retryAt"),slot.activeFamily(),
            reflected(slot,"nextReady"),svc.phase(),d,ground,dGround,boss.getY(),boss.getYRot(),boss.hasLineOfSight(target),terrain,clear,lift,caps);
    }

    private void fail(MinecraftServer s,Throwable t) {
        done=true;System.err.println("SEAL_TENTACLE_NATIVE_FAIL "+mode);t.printStackTrace();s.halt(false);
    }
    private static void check(boolean ok,String name){if(!ok)throw new AssertionError(name);}
}
